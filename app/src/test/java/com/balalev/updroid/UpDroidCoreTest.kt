package com.balalev.updroid

import com.balalev.updroid.data.source.AbiSelector
import com.balalev.updroid.data.source.GitHubRateLimitException
import com.balalev.updroid.domain.UpdateEngine
import com.balalev.updroid.domain.VersionComparator
import com.balalev.updroid.domain.model.AppUpdate
import com.balalev.updroid.domain.model.SourceId
import com.balalev.updroid.widget.RefreshWidgetAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpDroidCoreTest {

    @Test
    fun versionComparator_rejectsSameVersionAndDowngrades() {
        // Same versionName with higher versionCode (multi-ABI) must be rejected
        assertFalse(VersionComparator.isNewer(100, "591.1.0.72.94", 101, "591.1.0.72.94"))
        // Downgrade versionName even with higher versionCode must be rejected
        assertFalse(VersionComparator.isNewer(100, "3.7.2", 200, "1.9.9"))
        assertFalse(VersionComparator.isNewer(100, "12.53.0-prod.01", 200, "12.43.0-prod.01"))
        assertFalse(VersionComparator.isNewer(100, "5.2649.1", 200, "5.2632.1"))
        // Legitimate upgrade with both higher versionCode and versionName succeeds
        assertTrue(VersionComparator.isNewer(100, "6.2.2", 101, "6.2.3"))
        assertFalse(VersionComparator.isNewer(101, "1.0.0", 100, "2.0.0"))
    }

    @Test
    fun versionComparator_comparesSemverStringsCorrectly() {
        assertTrue(VersionComparator.isNewer(10, "1.9.9", 0, "v1.10.0"))
        assertTrue(VersionComparator.isNewer(10, "2.0.0-beta1", 0, "2.0.0"))
        assertFalse(VersionComparator.isNewer(10, "2.1.0", 0, "v2.0.9"))
        assertFalse(VersionComparator.isNewer(10, "1.5.0", 0, "1.5.0"))
    }

    @Test
    fun abiSelector_picksExactDeviceAbiFirst() {
        val candidates = listOf(
            AbiSelector.ApkCandidate("app-universal.apk", "https://example.com/u.apk"),
            AbiSelector.ApkCandidate("app-armeabi-v7a.apk", "https://example.com/v7.apk"),
            AbiSelector.ApkCandidate("app-arm64-v8a.apk", "https://example.com/v8.apk")
        )
        val selected = AbiSelector.selectBestApk(candidates, listOf("arm64-v8a", "armeabi-v7a"))
        assertEquals("app-arm64-v8a.apk", selected?.fileName)
    }

    @Test
    fun versionComparator_detectsPreReleasesAccurately() {
        assertTrue(VersionComparator.isPreRelease("2.0.0-beta1"))
        assertTrue(VersionComparator.isPreRelease("1.0.0-alpha"))
        assertTrue(VersionComparator.isPreRelease("158.0.0", "Chrome Beta 158.0.0"))
        assertTrue(VersionComparator.isPreRelease("1.2.3-rc2"))
        assertTrue(VersionComparator.isPreRelease("3.0.0-canary.4"))
        assertFalse(VersionComparator.isPreRelease("158.0.8127.42", "Chrome"))
        assertFalse(VersionComparator.isPreRelease("1.2.3", "Alphabet App"))
    }

    @Test
    fun abiSelector_fallsBackToUniversal() {
        val candidates = listOf(
            AbiSelector.ApkCandidate("app-x86_64.apk", "https://example.com/x86.apk"),
            AbiSelector.ApkCandidate("app-universal.apk", "https://example.com/u.apk")
        )
        val selected = AbiSelector.selectBestApk(candidates, listOf("arm64-v8a"))
        assertEquals("app-universal.apk", selected?.fileName)
    }

    @Test
    fun updateEngine_pinsSelfUpdateFirst() {
        val alphaApp = AppUpdate(
            packageName = "com.example.alpha",
            appName = "Alpha App",
            currentVersionName = "1.0",
            currentVersionCode = 1,
            newVersionName = "2.0",
            newVersionCode = 2,
            sourceId = SourceId.FDROID,
            downloadUrl = "https://example.com/alpha.apk",
            externalPageUrl = null
        )
        val selfUpdate = AppUpdate(
            packageName = UpdateEngine.SELF_PACKAGE_NAME,
            appName = "UpDroid",
            currentVersionName = "0.1.2",
            currentVersionCode = 3,
            newVersionName = "0.1.3",
            newVersionCode = 4,
            sourceId = SourceId.GITHUB,
            downloadUrl = "https://example.com/updroid.apk",
            externalPageUrl = null
        )
        val result = UpdateEngine.deduplicateUpdates(listOf(alphaApp, selfUpdate))
        assertEquals(2, result.size)
        assertEquals(UpdateEngine.SELF_PACKAGE_NAME, result.first().packageName)
    }

    @Test
    fun updateEngine_respectsSourcePriorityForSameVersion() {
        val fromAptoide = AppUpdate(
            packageName = "org.videolan.vlc",
            appName = "VLC",
            currentVersionName = "3.6.0",
            currentVersionCode = 360,
            newVersionName = "3.7.0",
            newVersionCode = 370,
            sourceId = SourceId.APTOIDE,
            downloadUrl = "https://aptoide.example/vlc.apk",
            externalPageUrl = null
        )
        val fromGitHub = fromAptoide.copy(
            sourceId = SourceId.GITHUB,
            downloadUrl = "https://github.example/vlc.apk"
        )

        val defaultOrder = UpdateEngine.deduplicateUpdates(
            listOf(fromAptoide, fromGitHub),
            sourcePriority = listOf(SourceId.GITHUB, SourceId.APTOIDE)
        )
        assertEquals(SourceId.GITHUB, defaultOrder.single().sourceId)

        val aptoideFirst = UpdateEngine.deduplicateUpdates(
            listOf(fromAptoide, fromGitHub),
            sourcePriority = listOf(SourceId.APTOIDE, SourceId.GITHUB)
        )
        assertEquals(SourceId.APTOIDE, aptoideFirst.single().sourceId)
    }

    @Test
    fun githubRateLimitAndWidgetActionContracts() {
        assertEquals("GITHUB_RATE_LIMIT", GitHubRateLimitException().message)
        val actionInstance = RefreshWidgetAction::class.java.getDeclaredConstructor().newInstance()
        assertNotNull(actionInstance)
    }
}
