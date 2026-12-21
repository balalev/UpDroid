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
 * Queries APKPure public web metadata pages cleanly.
 * Verifies the final URL and page content belong to the exact packageName to prevent
 * false positives from redirects or recommended-app pages.
 */
class ApkPureSource(
    private val httpClient: OkHttpClient
) : AppSource {

    override val sourceId: SourceId = SourceId.APKPURE

    override suspend fun checkUpdates(
        apps: List<InstalledApp>,
        context: SourceContext
    ): List<AppUpdate> = withContext(Dispatchers.IO) {
        if (apps.isEmpty()) return@withContext emptyList()
        val semaphore = Semaphore(4)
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
        val url = "https://apkpure.net/search?q=$encoded"
        val (_, html) = executeGet(url) ?: return@withContext emptyList()

        val doc = runCatching { Jsoup.parse(html, url) }.getOrNull() ?: return@withContext emptyList()
        val items = doc.select("a.first-info, li.search-dl a.dd, div.search-list a[href]")
        val results = mutableListOf<SearchResult>()
        val seen = mutableSetOf<String>()

        for (el in items) {
            val href = el.absUrl("href")
            val pkg = extractPackageFromUrl(href) ?: continue
            if (!seen.add(pkg)) continue

            val title = el.selectFirst("p.p1, .title, .name")?.text()?.trim()
                ?.ifBlank { null } ?: el.attr("title").trim().ifBlank { pkg }
            val icon = el.selectFirst("img")?.let { img ->
                img.absUrl("data-original").ifBlank { img.absUrl("src") }
            }

            results += SearchResult(
                packageName = pkg,
                name = title,
                summary = "APKPure",
                versionName = "Latest",
                versionCode = 0L,
                sourceId = sourceId,
                downloadUrl = "https://d.apkpure.net/b/APK/$pkg?version=latest",
                externalPageUrl = href,
                iconUrl = icon?.ifBlank { null }
            )
            if (results.size >= 15) break
        }
        results
    }

    private fun checkSingleApp(app: InstalledApp, context: SourceContext): AppUpdate? {
        val pageUrl = "https://apkpure.net/app/${app.packageName}"
        val (finalUrl, html) = executeGet(pageUrl) ?: return null

        // Reject redirects to homepage/404/unrelated pages
        if (!finalUrl.contains(app.packageName, ignoreCase = true) ||
            !html.contains(app.packageName, ignoreCase = true)
        ) {
            return null
        }

        val doc = runCatching { Jsoup.parse(html, finalUrl) }.getOrNull() ?: return null

        val versionText = doc.selectFirst("span[itemprop=softwareVersion], span.version")
            ?.text()
            ?.trim()
            ?.takeIf { it.isNotBlank() && it.any(Char::isDigit) }
            ?: return null

        val allowPreRelease = context.includePreReleases ||
            VersionComparator.isPreRelease(app.versionName, app.name)
        val pageTitle = doc.title()
        if (!allowPreRelease && VersionComparator.isPreRelease(versionText, pageTitle)) {
            return null
        }

        if (!VersionComparator.isNewer(app.versionCode, app.versionName, 0L, versionText)) {
            return null
        }

        val iconUrl = doc.selectFirst("meta[property=og:image]")?.attr("content")?.ifBlank { null }
        val changelog = doc.selectFirst("div.whatsnew, div.describe-whatnew")?.text()?.take(1500)

        return AppUpdate(
            packageName = app.packageName,
            appName = app.name,
            currentVersionName = app.versionName,
            currentVersionCode = app.versionCode,
            newVersionName = versionText,
            newVersionCode = 0L,
            sourceId = sourceId,
            downloadUrl = "https://d.apkpure.net/b/APK/${app.packageName}?version=latest",
            externalPageUrl = finalUrl,
            changelog = changelog,
            iconUrl = iconUrl
        )
    }

    private fun extractPackageFromUrl(url: String): String? {
        val segments = url.substringBefore("?").trimEnd('/').split('/')
        val candidate = segments.lastOrNull() ?: return null
        return if (candidate.contains('.') && candidate.matches(Regex("^[a-zA-Z0-9_]+(\\.[a-zA-Z0-9_]+)+$"))) {
            candidate
        } else {
            null
        }
    }

    private fun executeGet(url: String): Pair<String, String>? {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36")
            .header("Accept", "text/html,application/xhtml+xml")
            .header("Accept-Language", "en-US,en;q=0.9")
            .build()
        return runCatching {
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) null else (resp.request.url.toString() to resp.body.string())
            }
        }.getOrNull()
    }
}
