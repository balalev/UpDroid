package com.balalev.updroid.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.balalev.updroid.domain.model.BackgroundInterval
import com.balalev.updroid.domain.model.CustomFDroidRepo
import com.balalev.updroid.domain.model.SourceId
import com.balalev.updroid.domain.model.ThemeMode
import com.balalev.updroid.domain.model.TrackedRepo
import com.balalev.updroid.domain.model.UpdateHistoryEntry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "updroid_settings")

/** Separate file, because it is excluded from cloud backup (see data_extraction_rules.xml). */
private val Context.secretsStore: DataStore<Preferences> by preferencesDataStore(name = "updroid_secrets")

data class UserSettings(
    val enabledSources: Set<SourceId> = SourceId.DEFAULT_ENABLED,
    val sourcePriority: List<SourceId> = SourceId.entries,
    val ignoredPackages: Set<String> = emptySet(),
    val ignoredVersions: Set<String> = emptySet(),
    val trackedRepos: List<TrackedRepo> = emptyList(),
    val customFDroidRepos: List<CustomFDroidRepo> = emptyList(),
    val pinnedAppSources: Map<String, SourceId> = emptyMap(),
    val recentSearches: List<String> = emptyList(),
    val githubToken: String = "",
    val showSystemApps: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val backgroundInterval: BackgroundInterval = BackgroundInterval.HOURS_12,
    val wifiOnlyBackground: Boolean = true,
    val useShizuku: Boolean = false,
    val autoUpdateWithShizuku: Boolean = false,
    val includePreReleases: Boolean = false
)

class PreferencesRepository(private val context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private object Keys {
        val ENABLED_SOURCES = stringSetPreferencesKey("enabled_sources")
        val SOURCE_PRIORITY = stringPreferencesKey("source_priority_json")
        val IGNORED_PACKAGES = stringSetPreferencesKey("ignored_packages")
        val IGNORED_VERSIONS = stringSetPreferencesKey("ignored_versions")
        val TRACKED_REPOS = stringPreferencesKey("tracked_repos_json")
        val CUSTOM_FDROID_REPOS = stringPreferencesKey("custom_fdroid_repos_json")
        val PINNED_APP_SOURCES = stringPreferencesKey("pinned_app_sources_json")
        val RECENT_SEARCHES = stringPreferencesKey("recent_searches_json")
        val UPDATE_HISTORY = stringPreferencesKey("update_history_json")
        val GITHUB_TOKEN = stringPreferencesKey("github_token")
        val SHOW_SYSTEM_APPS = booleanPreferencesKey("show_system_apps")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val BACKGROUND_INTERVAL = stringPreferencesKey("background_interval")
        val WIFI_ONLY_BG = booleanPreferencesKey("wifi_only_bg")
        val USE_SHIZUKU = booleanPreferencesKey("use_shizuku")
        val AUTO_UPDATE_SHIZUKU = booleanPreferencesKey("auto_update_shizuku")
        val INCLUDE_PRE_RELEASES = booleanPreferencesKey("include_pre_releases")
        val NOTIFIED_UPDATES = stringSetPreferencesKey("notified_updates")
    }

    private val migrationMutex = Mutex()
    private var migrated = false

    /**
     * Moves the GitHub token out of the backed-up settings, and pins the enabled sources of existing
     * installations, so that changing the defaults does not switch off sources somebody already uses.
     */
    private suspend fun migrateOnce() = migrationMutex.withLock {
        if (migrated) return@withLock
        val current = context.dataStore.data.first()
        current[Keys.GITHUB_TOKEN]?.let { token ->
            context.secretsStore.edit { it[Keys.GITHUB_TOKEN] = token }
        }
        if (current[Keys.GITHUB_TOKEN] != null || current[Keys.ENABLED_SOURCES] == null) {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            val isUpgrade = info.lastUpdateTime > info.firstInstallTime
            context.dataStore.edit { prefs ->
                prefs.remove(Keys.GITHUB_TOKEN)
                if (prefs[Keys.ENABLED_SOURCES] == null) {
                    val sources = if (isUpgrade) SourceId.entries.toSet() else SourceId.DEFAULT_ENABLED
                    prefs[Keys.ENABLED_SOURCES] = sources.mapTo(mutableSetOf()) { it.name }
                }
            }
        }
        migrated = true
    }

    val settingsFlow: Flow<UserSettings> = combine(
        context.dataStore.data,
        context.secretsStore.data
    ) { prefs, secrets ->
        val enabled = prefs[Keys.ENABLED_SOURCES]?.mapNotNull { name ->
            runCatching { SourceId.valueOf(name) }.getOrNull()
        }?.toSet() ?: SourceId.DEFAULT_ENABLED

        val priority = prefs[Keys.SOURCE_PRIORITY]?.let { raw ->
            runCatching { json.decodeFromString<List<SourceId>>(raw) }.getOrNull()
        }?.let { saved ->
            val valid = saved.distinct()
            valid + SourceId.entries.filterNot { it in valid }
        } ?: SourceId.entries

        val tracked = prefs[Keys.TRACKED_REPOS]?.let { raw ->
            runCatching { json.decodeFromString<List<TrackedRepo>>(raw) }.getOrDefault(emptyList())
        } ?: emptyList()

        val customRepos = prefs[Keys.CUSTOM_FDROID_REPOS]?.let { raw ->
            runCatching { json.decodeFromString<List<CustomFDroidRepo>>(raw) }.getOrDefault(emptyList())
        } ?: emptyList()

        val pinnedSources = prefs[Keys.PINNED_APP_SOURCES]?.let { raw ->
            runCatching { json.decodeFromString<Map<String, SourceId>>(raw) }.getOrDefault(emptyMap())
        } ?: emptyMap()

        val recentSearches = prefs[Keys.RECENT_SEARCHES]?.let { raw ->
            runCatching { json.decodeFromString<List<String>>(raw) }.getOrDefault(emptyList())
        } ?: emptyList()

        val theme = prefs[Keys.THEME_MODE]?.let { raw ->
            runCatching { ThemeMode.valueOf(raw) }.getOrDefault(ThemeMode.SYSTEM)
        } ?: ThemeMode.SYSTEM

        val interval = prefs[Keys.BACKGROUND_INTERVAL]?.let { raw ->
            runCatching { BackgroundInterval.valueOf(raw) }.getOrDefault(BackgroundInterval.HOURS_12)
        } ?: BackgroundInterval.HOURS_12

        UserSettings(
            enabledSources = enabled,
            sourcePriority = priority,
            ignoredPackages = prefs[Keys.IGNORED_PACKAGES] ?: emptySet(),
            ignoredVersions = prefs[Keys.IGNORED_VERSIONS] ?: emptySet(),
            trackedRepos = tracked,
            customFDroidRepos = customRepos,
            pinnedAppSources = pinnedSources,
            recentSearches = recentSearches,
            githubToken = secrets[Keys.GITHUB_TOKEN] ?: "",
            showSystemApps = prefs[Keys.SHOW_SYSTEM_APPS] ?: false,
            themeMode = theme,
            dynamicColor = prefs[Keys.DYNAMIC_COLOR] ?: true,
            backgroundInterval = interval,
            wifiOnlyBackground = prefs[Keys.WIFI_ONLY_BG] ?: true,
            useShizuku = prefs[Keys.USE_SHIZUKU] ?: false,
            autoUpdateWithShizuku = prefs[Keys.AUTO_UPDATE_SHIZUKU] ?: false,
            includePreReleases = prefs[Keys.INCLUDE_PRE_RELEASES] ?: false
        )
    }.onStart { migrateOnce() }

    val updateHistoryFlow: Flow<List<UpdateHistoryEntry>> = context.dataStore.data.map { prefs ->
        prefs[Keys.UPDATE_HISTORY]?.let { raw ->
            runCatching { json.decodeFromString<List<UpdateHistoryEntry>>(raw) }.getOrDefault(emptyList())
        } ?: emptyList()
    }

    suspend fun setSourceEnabled(sourceId: SourceId, enabled: Boolean) {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.ENABLED_SOURCES]?.toMutableSet()
                ?: SourceId.DEFAULT_ENABLED.mapTo(mutableSetOf()) { it.name }
            if (enabled) current.add(sourceId.name) else current.remove(sourceId.name)
            prefs[Keys.ENABLED_SOURCES] = current
        }
    }

    suspend fun setSourcePriority(order: List<SourceId>) {
        context.dataStore.edit { prefs ->
            prefs[Keys.SOURCE_PRIORITY] = json.encodeToString(order)
        }
    }

    /**
     * Remembers [versionKeys] as announced. Returns true if any of them had not been announced before.
     * After an incomplete check use [keepPrevious], or updates of the failed sources are announced again.
     */
    suspend fun markNotified(versionKeys: Set<String>, keepPrevious: Boolean): Boolean {
        var hasNew = false
        context.dataStore.edit { prefs ->
            val previous = prefs[Keys.NOTIFIED_UPDATES].orEmpty()
            hasNew = (versionKeys - previous).isNotEmpty()
            prefs[Keys.NOTIFIED_UPDATES] = if (keepPrevious) previous + versionKeys else versionKeys
        }
        return hasNew
    }

    suspend fun addCustomFDroidRepo(name: String, url: String) {
        val cleanUrl = url.trim().trimEnd('/')
        if (cleanUrl.isBlank()) return
        val cleanName = name.trim().ifBlank {
            cleanUrl.removePrefix("https://").removePrefix("http://").substringBefore("/")
        }
        context.dataStore.edit { prefs ->
            val existing = prefs[Keys.CUSTOM_FDROID_REPOS]?.let { raw ->
                runCatching { json.decodeFromString<List<CustomFDroidRepo>>(raw) }.getOrDefault(emptyList())
            } ?: emptyList()
            val updated = existing.filterNot { it.url.equals(cleanUrl, ignoreCase = true) } +
                CustomFDroidRepo(name = cleanName, url = cleanUrl, enabled = true)
            prefs[Keys.CUSTOM_FDROID_REPOS] = json.encodeToString(updated)
        }
    }

    suspend fun toggleCustomFDroidRepo(url: String, enabled: Boolean) {
        context.dataStore.edit { prefs ->
            val existing = prefs[Keys.CUSTOM_FDROID_REPOS]?.let { raw ->
                runCatching { json.decodeFromString<List<CustomFDroidRepo>>(raw) }.getOrDefault(emptyList())
            } ?: emptyList()
            val updated = existing.map {
                if (it.url == url) it.copy(enabled = enabled) else it
            }
            prefs[Keys.CUSTOM_FDROID_REPOS] = json.encodeToString(updated)
        }
    }

    suspend fun removeCustomFDroidRepo(url: String) {
        context.dataStore.edit { prefs ->
            val existing = prefs[Keys.CUSTOM_FDROID_REPOS]?.let { raw ->
                runCatching { json.decodeFromString<List<CustomFDroidRepo>>(raw) }.getOrDefault(emptyList())
            } ?: emptyList()
            val updated = existing.filterNot { it.url == url }
            prefs[Keys.CUSTOM_FDROID_REPOS] = json.encodeToString(updated)
        }
    }

    suspend fun addHistoryEntry(entry: UpdateHistoryEntry) {
        context.dataStore.edit { prefs ->
            val existing = prefs[Keys.UPDATE_HISTORY]?.let { raw ->
                runCatching { json.decodeFromString<List<UpdateHistoryEntry>>(raw) }.getOrDefault(emptyList())
            } ?: emptyList()
            val updated = (listOf(entry) + existing).take(100)
            prefs[Keys.UPDATE_HISTORY] = json.encodeToString(updated)
        }
    }

    suspend fun clearHistory() {
        context.dataStore.edit { prefs ->
            prefs[Keys.UPDATE_HISTORY] = "[]"
        }
    }

    suspend fun setAutoUpdateWithShizuku(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.AUTO_UPDATE_SHIZUKU] = enabled
        }
    }

    suspend fun setPinnedAppSource(packageName: String, sourceId: SourceId?) {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.PINNED_APP_SOURCES]?.let { raw ->
                runCatching { json.decodeFromString<Map<String, SourceId>>(raw) }.getOrDefault(emptyMap())
            }?.toMutableMap() ?: mutableMapOf()
            if (sourceId == null) {
                current.remove(packageName)
            } else {
                current[packageName] = sourceId
            }
            prefs[Keys.PINNED_APP_SOURCES] = json.encodeToString(current)
        }
    }

    suspend fun addRecentSearch(query: String) {
        val trimmed = query.trim()
        if (trimmed.length < 2) return
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.RECENT_SEARCHES]?.let { raw ->
                runCatching { json.decodeFromString<List<String>>(raw) }.getOrDefault(emptyList())
            } ?: emptyList()
            val updated = mergeRecentSearch(current, trimmed)
            prefs[Keys.RECENT_SEARCHES] = json.encodeToString(updated)
        }
    }

    suspend fun clearRecentSearches() {
        context.dataStore.edit { prefs ->
            prefs[Keys.RECENT_SEARCHES] = "[]"
        }
    }

    suspend fun toggleIgnoredPackage(packageName: String) {
        context.dataStore.edit { prefs ->
            val current = (prefs[Keys.IGNORED_PACKAGES] ?: emptySet()).toMutableSet()
            if (!current.add(packageName)) {
                current.remove(packageName)
            }
            prefs[Keys.IGNORED_PACKAGES] = current
        }
    }

    suspend fun ignoreVersion(versionKey: String) {
        context.dataStore.edit { prefs ->
            val current = (prefs[Keys.IGNORED_VERSIONS] ?: emptySet()).toMutableSet()
            current.add(versionKey)
            prefs[Keys.IGNORED_VERSIONS] = current
        }
    }

    suspend fun clearIgnoredVersions() {
        context.dataStore.edit { prefs ->
            prefs[Keys.IGNORED_VERSIONS] = emptySet()
        }
    }

    suspend fun addTrackedRepo(repo: TrackedRepo) {
        context.dataStore.edit { prefs ->
            val existing = prefs[Keys.TRACKED_REPOS]?.let { raw ->
                runCatching { json.decodeFromString<List<TrackedRepo>>(raw) }.getOrDefault(emptyList())
            } ?: emptyList()
            val updated = existing.filterNot {
                it.packageName == repo.packageName && it.sourceId == repo.sourceId
            } + repo
            prefs[Keys.TRACKED_REPOS] = json.encodeToString(updated)
        }
    }

    suspend fun removeTrackedRepo(repo: TrackedRepo) {
        context.dataStore.edit { prefs ->
            val existing = prefs[Keys.TRACKED_REPOS]?.let { raw ->
                runCatching { json.decodeFromString<List<TrackedRepo>>(raw) }.getOrDefault(emptyList())
            } ?: emptyList()
            val updated = existing.filterNot {
                it.packageName == repo.packageName &&
                    it.sourceId == repo.sourceId &&
                    it.repoPath == repo.repoPath
            }
            prefs[Keys.TRACKED_REPOS] = json.encodeToString(updated)
        }
    }

    suspend fun setGithubToken(token: String) {
        context.secretsStore.edit { prefs ->
            prefs[Keys.GITHUB_TOKEN] = token.trim()
        }
    }

    suspend fun setShowSystemApps(show: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.SHOW_SYSTEM_APPS] = show
        }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = mode.name
        }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.DYNAMIC_COLOR] = enabled
        }
    }

    suspend fun setBackgroundInterval(interval: BackgroundInterval) {
        context.dataStore.edit { prefs ->
            prefs[Keys.BACKGROUND_INTERVAL] = interval.name
        }
    }

    suspend fun setWifiOnlyBackground(wifiOnly: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.WIFI_ONLY_BG] = wifiOnly
        }
    }

    suspend fun setUseShizuku(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.USE_SHIZUKU] = enabled
        }
    }

    suspend fun setIncludePreReleases(include: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.INCLUDE_PRE_RELEASES] = include
        }
    }

    suspend fun exportBackupJson(): String {
        val current = settingsFlow.first()
        val backup = SettingsBackup(
            enabledSources = current.enabledSources.toList(),
            sourcePriority = current.sourcePriority,
            ignoredPackages = current.ignoredPackages.toList(),
            ignoredVersions = current.ignoredVersions.toList(),
            trackedRepos = current.trackedRepos,
            customFDroidRepos = current.customFDroidRepos,
            pinnedAppSources = current.pinnedAppSources,
            showSystemApps = current.showSystemApps,
            themeMode = current.themeMode,
            dynamicColor = current.dynamicColor,
            backgroundInterval = current.backgroundInterval,
            wifiOnlyBackground = current.wifiOnlyBackground,
            useShizuku = current.useShizuku,
            autoUpdateWithShizuku = current.autoUpdateWithShizuku,
            includePreReleases = current.includePreReleases
        )
        val prettyJson = Json {
            prettyPrint = true
            encodeDefaults = true
        }
        return prettyJson.encodeToString(backup)
    }

    suspend fun importBackupJson(rawJson: String): Boolean {
        val backup = runCatching { json.decodeFromString<SettingsBackup>(rawJson) }.getOrNull()
            ?: return false
        context.dataStore.edit { prefs ->
            prefs[Keys.ENABLED_SOURCES] = backup.enabledSources.map { it.name }.toSet()
            prefs[Keys.SOURCE_PRIORITY] = json.encodeToString(backup.sourcePriority)
            prefs[Keys.IGNORED_PACKAGES] = backup.ignoredPackages.toSet()
            prefs[Keys.IGNORED_VERSIONS] = backup.ignoredVersions.toSet()
            prefs[Keys.TRACKED_REPOS] = json.encodeToString(backup.trackedRepos)
            prefs[Keys.CUSTOM_FDROID_REPOS] = json.encodeToString(backup.customFDroidRepos)
            prefs[Keys.PINNED_APP_SOURCES] = json.encodeToString(backup.pinnedAppSources)
            prefs[Keys.SHOW_SYSTEM_APPS] = backup.showSystemApps
            prefs[Keys.THEME_MODE] = backup.themeMode.name
            prefs[Keys.DYNAMIC_COLOR] = backup.dynamicColor
            prefs[Keys.BACKGROUND_INTERVAL] = backup.backgroundInterval.name
            prefs[Keys.WIFI_ONLY_BG] = backup.wifiOnlyBackground
            prefs[Keys.USE_SHIZUKU] = backup.useShizuku
            prefs[Keys.AUTO_UPDATE_SHIZUKU] = backup.autoUpdateWithShizuku
            prefs[Keys.INCLUDE_PRE_RELEASES] = backup.includePreReleases
        }
        return true
    }

    companion object {
        fun mergeRecentSearch(existing: List<String>, query: String, maxSize: Int = 8): List<String> {
            val clean = query.trim()
            if (clean.length < 2) return existing
            return (listOf(clean) + existing.filterNot { it.equals(clean, ignoreCase = true) }).take(maxSize)
        }
    }
}

@Serializable
private data class SettingsBackup(
    val schemaVersion: Int = 3,
    val enabledSources: List<SourceId> = SourceId.entries,
    val sourcePriority: List<SourceId> = SourceId.entries,
    val ignoredPackages: List<String> = emptyList(),
    val ignoredVersions: List<String> = emptyList(),
    val trackedRepos: List<TrackedRepo> = emptyList(),
    val customFDroidRepos: List<CustomFDroidRepo> = emptyList(),
    val pinnedAppSources: Map<String, SourceId> = emptyMap(),
    val showSystemApps: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val backgroundInterval: BackgroundInterval = BackgroundInterval.HOURS_12,
    val wifiOnlyBackground: Boolean = true,
    val useShizuku: Boolean = false,
    val autoUpdateWithShizuku: Boolean = false,
    val includePreReleases: Boolean = false
)
