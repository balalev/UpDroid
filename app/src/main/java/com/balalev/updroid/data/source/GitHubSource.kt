package com.balalev.updroid.data.source

import com.balalev.updroid.domain.VersionComparator
import com.balalev.updroid.domain.model.AppUpdate
import com.balalev.updroid.domain.model.InstalledApp
import com.balalev.updroid.domain.model.SearchResult
import com.balalev.updroid.domain.model.SourceId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.URLEncoder

class GitHubRateLimitException : IOException(ERROR_CODE) {
    companion object {
        const val ERROR_CODE = "GITHUB_RATE_LIMIT"
    }
}

class GitHubSource(
    private val httpClient: OkHttpClient,
    private val json: Json
) : AppSource {

    override val sourceId: SourceId = SourceId.GITHUB

    override suspend fun checkUpdates(
        apps: List<InstalledApp>,
        context: SourceContext
    ): List<AppUpdate> = withContext(Dispatchers.IO) {
        val repoMap = buildRepoMap(context)
        val matchedApps = apps.mapNotNull { app ->
            val repo = repoMap[app.packageName] ?: return@mapNotNull null
            app to repo
        }
        if (matchedApps.isEmpty()) return@withContext emptyList()

        val semaphore = Semaphore(6)
        coroutineScope {
            matchedApps.map { (app, repoPath) ->
                async {
                    semaphore.withPermit {
                        context.reporting { checkSingleRepo(app, repoPath, context) }
                    }
                }
            }.awaitAll().filterNotNull()
        }
    }

    override suspend fun search(
        query: String,
        context: SourceContext
    ): List<SearchResult> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.length < 2) return@withContext emptyList()

        val encoded = URLEncoder.encode("$trimmed android", "UTF-8")
        val url = "https://api.github.com/search/repositories?q=$encoded&sort=stars&order=desc&per_page=10"
        val responseBody = executeGet(url, context.githubToken) ?: return@withContext emptyList()
        val searchResponse = runCatching {
            json.decodeFromString<GitHubSearchResponse>(responseBody)
        }.getOrNull() ?: return@withContext emptyList()

        // Known repositories are reported under their real package name, so they match installed apps.
        val packageByRepo = buildRepoMap(context).entries.associate { (pkg, repo) -> repo.lowercase() to pkg }
        val semaphore = Semaphore(4)
        coroutineScope {
            searchResponse.items.take(8).map { repo ->
                async {
                    semaphore.withPermit {
                        val release = context.reporting {
                            fetchReleases(repo.fullName, context.githubToken, includePreReleases = false).firstOrNull()
                        } ?: return@withPermit null
                        val bestApk = selectReleaseApk(release, context.deviceAbis) ?: return@withPermit null
                        SearchResult(
                            packageName = packageByRepo[repo.fullName.lowercase()] ?: repo.fullName,
                            name = repo.name,
                            summary = repo.description ?: repo.fullName,
                            versionName = release.tagName.removePrefix("v"),
                            versionCode = 0L,
                            sourceId = sourceId,
                            downloadUrl = bestApk.downloadUrl,
                            externalPageUrl = release.htmlUrl,
                            iconUrl = repo.owner?.avatarUrl,
                            fileSizeBytes = bestApk.sizeBytes,
                            isSplitArchive = bestApk.fileName.endsWith(".apks", true) ||
                                bestApk.fileName.endsWith(".xapk", true)
                        )
                    }
                }
            }.awaitAll().filterNotNull()
        }
    }

    private fun checkSingleRepo(
        app: InstalledApp,
        repoPath: String,
        context: SourceContext
    ): AppUpdate? {
        val allowPreRelease = context.includePreReleases ||
            VersionComparator.isPreRelease(app.versionName, app.name)
        val (release, bestApk) = fetchReleases(repoPath, context.githubToken, allowPreRelease)
            .firstNotNullOfOrNull { release ->
                selectReleaseApk(release, context.deviceAbis)?.let { release to it }
            } ?: return null
        val remoteVersion = release.tagName.ifBlank { release.name ?: return null }

        if (!allowPreRelease && (release.prerelease || VersionComparator.isPreRelease(remoteVersion, release.name.orEmpty()))) {
            return null
        }

        if (!VersionComparator.isNewer(app.versionCode, app.versionName, 0L, remoteVersion)) {
            return null
        }

        return AppUpdate(
            packageName = app.packageName,
            appName = app.name,
            currentVersionName = app.versionName,
            currentVersionCode = app.versionCode,
            newVersionName = remoteVersion.removePrefix("v"),
            newVersionCode = 0L,
            sourceId = sourceId,
            downloadUrl = bestApk.downloadUrl,
            externalPageUrl = release.htmlUrl,
            changelog = release.body?.take(2000),
            iconUrl = null,
            fileSizeBytes = bestApk.sizeBytes,
            isSplitArchive = bestApk.fileName.endsWith(".apks", true) ||
                bestApk.fileName.endsWith(".xapk", true)
        )
    }

    /** Newest first. "releases/latest" never contains pre-releases, those are only in the full list. */
    private fun fetchReleases(repoPath: String, token: String, includePreReleases: Boolean): List<GitHubRelease> {
        val base = "https://api.github.com/repos/$repoPath/releases"
        return if (includePreReleases) {
            val body = executeGet("$base?per_page=10", token) ?: return emptyList()
            runCatching { json.decodeFromString<List<GitHubRelease>>(body) }.getOrDefault(emptyList())
        } else {
            val body = executeGet("$base/latest", token) ?: return emptyList()
            listOfNotNull(runCatching { json.decodeFromString<GitHubRelease>(body) }.getOrNull())
        }
    }

    private fun selectReleaseApk(
        release: GitHubRelease,
        deviceAbis: List<String>
    ): AbiSelector.ApkCandidate? {
        val candidates = release.assets.map {
            AbiSelector.ApkCandidate(
                fileName = it.name,
                downloadUrl = it.browserDownloadUrl,
                sizeBytes = it.size
            )
        }
        return AbiSelector.selectBestApk(candidates, deviceAbis)
    }

    private fun executeGet(url: String, token: String): String? {
        val builder = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "UpDroid/1.0 (Android)")
        if (token.isNotBlank()) {
            builder.header("Authorization", "Bearer $token")
        }
        return httpClient.newCall(builder.build()).execute().use { response ->
            val body = response.body.string()
            val rateLimited = response.code == 429 || response.code == 403 &&
                (response.header("X-RateLimit-Remaining") == "0" || body.contains("rate limit", ignoreCase = true))
            when {
                rateLimited -> throw GitHubRateLimitException()
                response.isSuccessful -> body
                response.code == 401 || response.code == 403 || response.code >= 500 ->
                    throw SourceHttpException(response.code)
                else -> null
            }
        }
    }

    private fun buildRepoMap(context: SourceContext): Map<String, String> {
        val combined = BUILTIN_REPOS.toMutableMap()
        context.trackedRepos
            .filter { it.sourceId == SourceId.GITHUB }
            .forEach { combined[it.packageName] = it.repoPath.trim('/') }
        return combined
    }

    companion object {
        val BUILTIN_REPOS: Map<String, String> = mapOf(
            "com.balalev.updroid" to "balalev/UpDroid",
            "dev.imranr.obtainium" to "ImranR98/Obtainium",
            "org.schabi.newpipe" to "TeamNewPipe/NewPipe",
            "com.junkfood.seal" to "JunkFood02/Seal",
            "app.mihon" to "mihonapp/mihon",
            "org.koitharu.kotatsu" to "KotatsuApp/Kotatsu",
            "de.danoeh.antennapod" to "AntennaPod/AntennaPod",
            "com.x8bit.bitwarden" to "bitwarden/android",
            "org.localsend.localsend_app" to "localsend/localsend",
            "com.termux" to "termux/termux-app",
            "com.vrem.wifianalyzer" to "VREMSoftwareDevelopment/WiFiAnalyzer",
            "net.osmand.plus" to "osmandapp/OsmAnd",
            "org.telegram.messenger.web" to "Telegram-FOSS-Team/Telegram-FOSS",
            "com.github.libretube" to "libre-tube/LibreTube",
            "com.zionhuang.music" to "z-huang/InnerTune",
            "app.lawnchair" to "LawnchairLauncher/lawnchair",
            "com.looker.droidify" to "Droid-ify/client",
            "com.machiav3lli.fdroid" to "NeoApplications/Neo-Store",
            "org.kiwix.kiwixmobile" to "kiwix/kiwix-android",
            "com.topjohnwu.magisk" to "topjohnwu/Magisk",
            "moe.shizuku.privileged.api" to "RikkaApps/Shizuku",
            "com.amaze.filemanager" to "TeamAmaze/AmazeFileManager",
            "me.zhanghai.android.files" to "zhanghai/MaterialFiles",
            "com.beemdevelopment.aegis" to "beemdevelopment/Aegis",
            "com.kunzisoft.keepass.libre" to "Kunzisoft/KeePassDX",
            "org.videolan.vlc" to "videolan/vlc-android",
            "com.bnyro.translate" to "you-apps/TranslateYou",
            "com.bnyro.recorder" to "you-apps/RecordYou"
        )
    }
}

@Serializable
private data class GitHubSearchResponse(
    val items: List<GitHubRepoItem> = emptyList()
)

@Serializable
private data class GitHubRepoItem(
    val name: String,
    @SerialName("full_name") val fullName: String,
    val description: String? = null,
    val owner: GitHubOwner? = null
)

@Serializable
private data class GitHubOwner(
    @SerialName("avatar_url") val avatarUrl: String? = null
)

@Serializable
private data class GitHubRelease(
    @SerialName("tag_name") val tagName: String = "",
    val name: String? = null,
    val body: String? = null,
    val prerelease: Boolean = false,
    @SerialName("html_url") val htmlUrl: String? = null,
    val assets: List<GitHubAsset> = emptyList()
)

@Serializable
private data class GitHubAsset(
    val name: String,
    val size: Long? = null,
    @SerialName("browser_download_url") val browserDownloadUrl: String
)
