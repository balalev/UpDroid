package com.balalev.updroid

import com.balalev.updroid.data.source.GitHubRateLimitException
import com.balalev.updroid.domain.model.AppUpdate
import com.balalev.updroid.domain.model.CustomFDroidRepo
import com.balalev.updroid.domain.model.SourceId
import com.balalev.updroid.domain.model.UpdateHistoryEntry
import com.balalev.updroid.widget.RefreshWidgetAction
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class ModelsAndWidgetContractTest {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Test
    fun ignoreVersionKeyUsesVersionCodeWhenPositiveOtherwiseVersionName() {
        val withCode = AppUpdate(
            "com.a", "A", "1.0", 1, "2.0", 42, SourceId.FDROID, null, null
        )
        assertEquals("com.a:42", withCode.ignoreVersionKey)

        val withoutCode = withCode.copy(newVersionCode = 0L)
        assertEquals("com.a:2.0", withoutCode.ignoreVersionKey)
    }

    @Test
    fun customFDroidRepoAndHistoryRoundTripSerialization() {
        val repo = CustomFDroidRepo("microG", "https://microg.org/fdroid/repo", true)
        val decodedRepo = json.decodeFromString<CustomFDroidRepo>(json.encodeToString(repo))
        assertEquals(repo, decodedRepo)

        val entry = UpdateHistoryEntry(
            packageName = "com.balalev.updroid",
            appName = "UpDroid",
            fromVersion = "0.1.2",
            toVersion = "0.2.0",
            sourceId = SourceId.GITHUB,
            timestampMillis = 1_700_000_000_000L,
            autoInstalled = true
        )
        val decodedEntry = json.decodeFromString<UpdateHistoryEntry>(json.encodeToString(entry))
        assertEquals(entry, decodedEntry)
    }

    @Test
    fun widgetActionHasZeroArgPublicConstructorForGlanceReflection() {
        val instance = RefreshWidgetAction::class.java.getDeclaredConstructor().newInstance()
        assertNotNull(instance)
    }

    @Test
    fun githubRateLimitExceptionCarriesExpectedErrorCode() {
        assertEquals("GITHUB_RATE_LIMIT", GitHubRateLimitException().message)
    }
}
