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
import java.net.URLEncoder

class GitLabSource(
    private val httpClient: OkHttpClient,
    private val json: Json
) : AppSource {

    override val sourceId: SourceId = SourceId.GITLAB

    override suspend fun checkUpdates(
        apps: List<InstalledApp>,
        context: SourceContext
    ): List<AppUpdate> = withContext(Dispatchers.IO) {
        val repoMap = buildRepoMap(context)
        val matched = apps.mapNotNull { app ->
            val projectPath = repoMap[app.packageName] ?: return@mapNotNull null
            app to projectPath
        }
        if (matched.isEmpty()) return@withContext emptyList()

        val semaphore = Semaphore(6)
        coroutineScope {
            matched.map { (app, projectPath) ->
                async {
                    semaphore.withPermit {
                        context.reporting { checkSingleProject(app, projectPath, context) }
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

        val encoded = URLEncoder.encode(trimmed, "UTF-8")
        val url = "https://gitlab.com/api/v4/projects?search=$encoded&order_by=star_count&sort=desc&per_page=8"
        val body = executeGet(url) ?: return@withContext emptyList()
        val projects = runCatching {
            json.decodeFromString<List<GitLabProject>>(body)
        }.getOrDefault(emptyList())

        val packageByProject = buildRepoMap(context).entries.associate { (pkg, path) -> path.lowercase() to pkg }
        val semaphore = Semaphore(4)
        coroutineScope {
            projects.take(6).map { project ->
                async {
                    semaphore.withPermit {
                        val release = context.reporting { fetchLatestRelease(project.pathWithNamespace) }
                            ?: return@withPermit null
                        val bestApk = selectReleaseApk(release, context.deviceAbis) ?: return@withPermit null
                        SearchResult(
                            packageName = packageByProject[project.pathWithNamespace.lowercase()]
                                ?: project.pathWithNamespace,
                            name = project.name,
                            summary = project.description ?: project.pathWithNamespace,
                            versionName = release.tagName.removePrefix("v"),
                            versionCode = 0L,
                            sourceId = sourceId,
                            downloadUrl = bestApk.downloadUrl,
                            externalPageUrl = release.links?.self ?: project.webUrl,
                            iconUrl = project.avatarUrl
                        )
                    }
                }
            }.awaitAll().filterNotNull()
        }
    }

    private fun checkSingleProject(
        app: InstalledApp,
        projectPath: String,
        context: SourceContext
    ): AppUpdate? {
        val release = fetchLatestRelease(projectPath) ?: return null
        val bestApk = selectReleaseApk(release, context.deviceAbis) ?: return null
        val remoteVersion = release.tagName.ifBlank { release.name ?: return null }

        val allowPreRelease = context.includePreReleases ||
            VersionComparator.isPreRelease(app.versionName, app.name)
        if (!allowPreRelease && VersionComparator.isPreRelease(remoteVersion, release.name.orEmpty())) {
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
            externalPageUrl = release.links?.self ?: "https://gitlab.com/$projectPath/-/releases",
            changelog = release.description?.take(2000)
        )
    }

    private fun fetchLatestRelease(projectPath: String): GitLabRelease? {
        val encodedPath = URLEncoder.encode(projectPath, "UTF-8")
        val url = "https://gitlab.com/api/v4/projects/$encodedPath/releases?per_page=1"
        val body = executeGet(url) ?: return null
        return runCatching {
            json.decodeFromString<List<GitLabRelease>>(body).firstOrNull()
        }.getOrNull()
    }

    private fun selectReleaseApk(
        release: GitLabRelease,
        deviceAbis: List<String>
    ): AbiSelector.ApkCandidate? {
        val candidates = release.assets?.links?.map { link ->
            AbiSelector.ApkCandidate(
                fileName = link.name.ifBlank { link.directAssetUrl ?: link.url },
                downloadUrl = link.directAssetUrl ?: link.url
            )
        }.orEmpty()
        return AbiSelector.selectBestApk(candidates, deviceAbis)
    }

    private fun executeGet(url: String): String? {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "UpDroid/1.0 (Android)")
            .build()
        return httpClient.fetchPage(req)?.body
    }

    private fun buildRepoMap(context: SourceContext): Map<String, String> {
        val combined = BUILTIN_PROJECTS.toMutableMap()
        context.trackedRepos
            .filter { it.sourceId == SourceId.GITLAB }
            .forEach { combined[it.packageName] = it.repoPath.trim('/') }
        return combined
    }

    companion object {
        val BUILTIN_PROJECTS: Map<String, String> = mapOf(
            "com.aurora.store" to "AuroraOSS/AuroraStore",
            "com.aurora.adroid" to "AuroraOSS/AuroraDroid",
            "org.fdroid.fdroid" to "fdroid/fdroidclient"
        )
    }
}

@Serializable
private data class GitLabProject(
    val name: String,
    @SerialName("path_with_namespace") val pathWithNamespace: String,
    val description: String? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("web_url") val webUrl: String? = null
)

@Serializable
private data class GitLabRelease(
    @SerialName("tag_name") val tagName: String = "",
    val name: String? = null,
    val description: String? = null,
    val assets: GitLabAssets? = null,
    @SerialName("_links") val links: GitLabReleaseLinks? = null
)

@Serializable
private data class GitLabAssets(
    val links: List<GitLabAssetLink> = emptyList()
)

@Serializable
private data class GitLabAssetLink(
    val name: String = "",
    val url: String = "",
    @SerialName("direct_asset_url") val directAssetUrl: String? = null
)

@Serializable
private data class GitLabReleaseLinks(
    val self: String? = null
)
