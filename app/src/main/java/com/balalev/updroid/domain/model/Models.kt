package com.balalev.updroid.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class SourceId(
    val displayName: String,
    /** Web pages that are queried once per app, so the site learns every checked package name. */
    val looksUpEachApp: Boolean = false
) {
    FDROID(
        displayName = "F-Droid"
    ),
    IZZY_ON_DROID(
        displayName = "IzzyOnDroid"
    ),
    GITHUB(
        displayName = "GitHub"
    ),
    GITLAB(
        displayName = "GitLab"
    ),
    APTOIDE(
        displayName = "Aptoide",
        looksUpEachApp = true
    ),
    APKPURE(
        displayName = "APKPure",
        looksUpEachApp = true
    ),
    APKMIRROR(
        displayName = "APKMirror",
        looksUpEachApp = true
    );

    companion object {
        /** Scraped catalogs are opt-in on new installations. */
        val DEFAULT_ENABLED: Set<SourceId> = entries.toSet() - setOf(APKPURE, APKMIRROR)
    }
}

@Serializable
enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK
}

@Serializable
enum class BackgroundInterval(val hours: Long) {
    OFF(0L),
    HOURS_6(6L),
    HOURS_12(12L),
    HOURS_24(24L)
}

@Serializable
data class TrackedRepo(
    val packageName: String,
    val sourceId: SourceId,
    val repoPath: String
)

@Serializable
data class CustomFDroidRepo(
    val name: String,
    val url: String,
    val enabled: Boolean = true
) {
    companion object {
        val PRESETS: List<CustomFDroidRepo> = listOf(
            CustomFDroidRepo("microG", "https://microg.org/fdroid/repo"),
            CustomFDroidRepo("Guardian Project", "https://guardianproject.info/fdroid/repo"),
            CustomFDroidRepo("Molly", "https://molly.im/fdroid/foss/fdroid/repo"),
            CustomFDroidRepo("Cromite", "https://www.cromite.org/fdroid/repo"),
            CustomFDroidRepo("Bitwarden", "https://mobileapp.bitwarden.com/fdroid/repo")
        )
    }
}

@Serializable
data class UpdateHistoryEntry(
    val packageName: String,
    val appName: String,
    val fromVersion: String,
    val toVersion: String,
    val sourceId: SourceId,
    val timestampMillis: Long,
    val autoInstalled: Boolean = false
)

data class InstalledApp(
    val packageName: String,
    val name: String,
    val versionName: String,
    val versionCode: Long,
    val isSystemApp: Boolean,
    val installerPackage: String?,
    val lastUpdateTime: Long,
    val signingSha1: Set<String> = emptySet(),
    val signingSha256: Set<String> = emptySet()
)

data class AppUpdate(
    val packageName: String,
    val appName: String,
    val currentVersionName: String,
    val currentVersionCode: Long,
    val newVersionName: String,
    val newVersionCode: Long,
    val sourceId: SourceId,
    val downloadUrl: String?,
    val externalPageUrl: String?,
    val changelog: String? = null,
    val iconUrl: String? = null,
    val fileSizeBytes: Long? = null,
    val isSplitArchive: Boolean = false
) {
    val ignoreVersionKey: String
        get() = if (newVersionCode > 0L) "$packageName:$newVersionCode" else "$packageName:$newVersionName"
}

data class SearchResult(
    val packageName: String,
    val name: String,
    val summary: String,
    val versionName: String,
    val versionCode: Long,
    val sourceId: SourceId,
    val downloadUrl: String?,
    val externalPageUrl: String?,
    val iconUrl: String? = null,
    val fileSizeBytes: Long? = null,
    val isSplitArchive: Boolean = false,
    /** Third-party store or person that uploaded the file, if the source is not curated. */
    val uploader: String? = null
)

sealed interface InstallTaskState {
    data object Idle : InstallTaskState
    data class Downloading(
        val progress: Float,
        val bytesRead: Long,
        val totalBytes: Long
    ) : InstallTaskState
    data object Installing : InstallTaskState
    data object PendingUserAction : InstallTaskState
    data object Success : InstallTaskState
    data class Error(val message: String) : InstallTaskState
}

data class SourceScanStatus(
    val sourceId: SourceId,
    val isRunning: Boolean,
    val foundCount: Int = 0,
    val error: String? = null
)
