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

class AptoideSource(
    private val httpClient: OkHttpClient,
    private val json: Json
) : AppSource {

    override val sourceId: SourceId = SourceId.APTOIDE

    override suspend fun checkUpdates(
        apps: List<InstalledApp>,
        context: SourceContext
    ): List<AppUpdate> = withContext(Dispatchers.IO) {
        if (apps.isEmpty()) return@withContext emptyList()
        val semaphore = Semaphore(8)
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
        val url = "https://ws75.aptoide.com/api/7/apps/search/query=$encoded/limit=20"
        val body = executeGet(url) ?: return@withContext emptyList()
        val response = runCatching {
            json.decodeFromString<AptoideSearchResponse>(body)
        }.getOrNull() ?: return@withContext emptyList()

        response.datalist?.list.orEmpty().mapNotNull { item ->
            val file = item.file ?: return@mapNotNull null
            SearchResult(
                packageName = item.packageName,
                name = item.name,
                summary = item.store?.name?.let { "Aptoide • $it" } ?: "Aptoide",
                versionName = file.vername,
                versionCode = file.vercode,
                sourceId = sourceId,
                downloadUrl = file.path,
                externalPageUrl = "https://en.aptoide.com/app/${item.packageName}",
                iconUrl = item.icon,
                fileSizeBytes = item.size
            )
        }
    }

    private fun checkSingleApp(app: InstalledApp, context: SourceContext): AppUpdate? {
        val url = "https://ws75.aptoide.com/api/7/app/getMeta/package_name=${app.packageName}"
        val body = executeGet(url) ?: return null
        val meta = runCatching {
            json.decodeFromString<AptoideMetaResponse>(body)
        }.getOrNull()?.data ?: return null

        // Strictly verify exact package match
        if (!meta.packageName.equals(app.packageName, ignoreCase = true)) {
            return null
        }

        val file = meta.file ?: return null

        // Only accept TRUSTED APKs on Aptoide to block spam/modded uploads (e.g. fake 899.9999.999)
        if (!file.malware?.rank.equals("TRUSTED", ignoreCase = true)) {
            return null
        }

        // Verify signing certificate SHA-1 matches the installed app
        if (app.signingSha1.isNotEmpty()) {
            val remoteSha1 = file.signature?.sha1
                ?.replace(":", "")
                ?.uppercase()
                ?.takeIf { it.isNotBlank() }
                ?: return null
            if (remoteSha1 !in app.signingSha1) {
                return null
            }
        }

        // Skip beta/alpha/canary/dev builds unless pre-releases are enabled
        val allowPreRelease = context.includePreReleases ||
            VersionComparator.isPreRelease(app.versionName, app.name)
        if (!allowPreRelease && VersionComparator.isPreRelease(file.vername, meta.name)) {
            return null
        }

        if (!VersionComparator.isNewer(app.versionCode, app.versionName, file.vercode, file.vername)) {
            return null
        }

        return AppUpdate(
            packageName = app.packageName,
            appName = app.name,
            currentVersionName = app.versionName,
            currentVersionCode = app.versionCode,
            newVersionName = file.vername,
            newVersionCode = file.vercode,
            sourceId = sourceId,
            downloadUrl = file.path,
            externalPageUrl = "https://en.aptoide.com/app/${app.packageName}",
            changelog = meta.media?.news,
            iconUrl = meta.icon,
            fileSizeBytes = meta.size
        )
    }

    private fun executeGet(url: String): String? {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "UpDroid/1.0 (Android)")
            .build()
        return runCatching {
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) null else resp.body.string()
            }
        }.getOrNull()
    }
}

@Serializable
private data class AptoideMetaResponse(
    val data: AptoideAppData? = null
)

@Serializable
private data class AptoideSearchResponse(
    val datalist: AptoideDataList? = null
)

@Serializable
private data class AptoideDataList(
    val list: List<AptoideAppData> = emptyList()
)

@Serializable
private data class AptoideAppData(
    val name: String = "",
    @SerialName("package") val packageName: String = "",
    val icon: String? = null,
    val size: Long? = null,
    val file: AptoideFile? = null,
    val store: AptoideStore? = null,
    val media: AptoideMedia? = null
)

@Serializable
private data class AptoideFile(
    val vername: String = "",
    val vercode: Long = 0L,
    val path: String? = null,
    val malware: AptoideMalware? = null,
    val signature: AptoideSignature? = null
)

@Serializable
private data class AptoideMalware(
    val rank: String? = null
)

@Serializable
private data class AptoideSignature(
    val sha1: String? = null
)

@Serializable
private data class AptoideStore(
    val name: String? = null
)

@Serializable
private data class AptoideMedia(
    val news: String? = null
)
