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
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import java.net.URLEncoder

/**
 * Queries APKMirror public search and release pages.
 * Strictly validates that returned releases match the installed app name and filters
 * out beta/alpha/canary builds unless pre-releases are enabled.
 */
class ApkMirrorSource(
    private val httpClient: OkHttpClient
) : AppSource {

    override val sourceId: SourceId = SourceId.APKMIRROR

    override suspend fun checkUpdates(
        apps: List<InstalledApp>,
        context: SourceContext
    ): List<AppUpdate> = withContext(Dispatchers.IO) {
        if (apps.isEmpty()) return@withContext emptyList()
        val semaphore = Semaphore(3)
        coroutineScope {
            apps.map { app ->
                async {
                    semaphore.withPermit {
                        checkSingleApp(app, context)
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
        val url = "https://www.apkmirror.com/?post_type=app_release&searchtype=apk&s=$encoded"
        val html = executeGet(url) ?: return@withContext emptyList()
        val doc = runCatching { Jsoup.parse(html, url) }.getOrNull() ?: return@withContext emptyList()

        val rows = doc.select("#primary div.listWidget div.appRow, div.listWidget div.appRow")
        val results = mutableListOf<SearchResult>()
        val seen = mutableSetOf<String>()

        for (row in rows) {
            val titleLink = row.selectFirst("h5.appRowTitle a.fontBlack") ?: continue
            val fullTitle = titleLink.text().trim()
            val href = titleLink.absUrl("href")
            if (href.isBlank() || !seen.add(href)) continue

            val version = extractVersionFromTitle(fullTitle) ?: continue
            val appName = fullTitle.substringBefore(version).trim()
            val icon = row.selectFirst("img")?.absUrl("src")?.ifBlank { null }

            results += SearchResult(
                packageName = href.trimEnd('/').substringAfterLast('/'),
                name = appName.ifBlank { fullTitle },
                summary = "APKMirror",
                versionName = version,
                versionCode = 0L,
                sourceId = sourceId,
                downloadUrl = null,
                externalPageUrl = href,
                iconUrl = icon
            )
            if (results.size >= 15) break
        }
        results
    }

    private fun checkSingleApp(app: InstalledApp, context: SourceContext): AppUpdate? {
        val encoded = URLEncoder.encode(app.packageName, "UTF-8")
        val searchUrl = "https://www.apkmirror.com/?post_type=app_release&searchtype=apk&s=$encoded"
        val html = executeGet(searchUrl) ?: return null
        val doc = runCatching { Jsoup.parse(html, searchUrl) }.getOrNull() ?: return null

        // Only inspect primary search result rows — never sidebar/popular widgets!
        val primary = doc.selectFirst("#primary") ?: return null
        val rows = primary.select("div.listWidget div.appRow")
        if (rows.isEmpty()) return null

        val normalizedInstalledName = normalizeAppName(app.name)
        val allowPreRelease = context.includePreReleases ||
            VersionComparator.isPreRelease(app.versionName, app.name)

        for (row in rows) {
            val titleLink = row.selectFirst("h5.appRowTitle a.fontBlack") ?: continue
            val fullTitle = titleLink.text().trim()
            val releaseUrl = titleLink.absUrl("href").ifBlank { continue }
            val remoteVersion = extractVersionFromTitle(fullTitle) ?: continue

            // Reject pre-releases (beta/alpha/canary/dev) unless opted in
            if (!allowPreRelease && VersionComparator.isPreRelease(remoteVersion, fullTitle)) {
                continue
            }

            // Strictly verify the release title matches the installed app name
            val candidateTitleName = normalizeAppName(fullTitle.substringBefore(remoteVersion))
            if (candidateTitleName != normalizedInstalledName) {
                continue
            }

            if (!VersionComparator.isNewer(app.versionCode, app.versionName, 0L, remoteVersion)) {
                return null
            }

            val icon = row.selectFirst("img")?.absUrl("src")?.ifBlank { null }

            return AppUpdate(
                packageName = app.packageName,
                appName = app.name,
                currentVersionName = app.versionName,
                currentVersionCode = app.versionCode,
                newVersionName = remoteVersion,
                newVersionCode = 0L,
                sourceId = sourceId,
                downloadUrl = null,
                externalPageUrl = releaseUrl,
                iconUrl = icon
            )
        }
        return null
    }

    private fun normalizeAppName(name: String): String {
        return name.lowercase()
            .replace(Regex("[^a-z0-9]"), "")
            .trim()
    }

    private fun extractVersionFromTitle(title: String): String? {
        val regex = Regex("""\b(\d+\.\d+(?:\.\d+)*(?:-[a-zA-Z0-9.]+)?)\b""")
        return regex.findAll(title).lastOrNull()?.groupValues?.getOrNull(1)
    }

    private fun executeGet(url: String): String? {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "UpDroid/1.0 (Android)")
            .header("Accept", "text/html,application/xhtml+xml")
            .build()
        return runCatching {
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) null else resp.body.string()
            }
        }.getOrNull()
    }
}
