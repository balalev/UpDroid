package com.balalev.updroid

import android.content.Context
import com.balalev.updroid.data.InstalledAppsRepository
import com.balalev.updroid.data.prefs.PreferencesRepository
import com.balalev.updroid.data.source.ApkMirrorSource
import com.balalev.updroid.data.source.ApkPureSource
import com.balalev.updroid.data.source.AppSource
import com.balalev.updroid.data.source.AptoideSource
import com.balalev.updroid.data.source.FDroidRepoSource
import com.balalev.updroid.data.source.GitHubSource
import com.balalev.updroid.data.source.GitLabSource
import com.balalev.updroid.domain.UpdateEngine
import com.balalev.updroid.domain.model.SourceId
import com.balalev.updroid.installer.ApkDownloader
import com.balalev.updroid.installer.ApkInstaller
import com.balalev.updroid.worker.UpdateWorkScheduler
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okio.ByteString.Companion.encodeUtf8
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

class AppContainer(context: Context) {

    val appContext: Context = context.applicationContext

    val json: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    val preferencesRepository = PreferencesRepository(appContext)
    val installedAppsRepository = InstalledAppsRepository(appContext)

    val sources: List<AppSource> = listOf(
        FDroidRepoSource(
            sourceId = SourceId.FDROID,
            repoBaseUrl = "https://f-droid.org/repo",
            cacheDir = appContext.cacheDir,
            httpClient = httpClient,
            json = json
        ),
        FDroidRepoSource(
            sourceId = SourceId.IZZY_ON_DROID,
            repoBaseUrl = "https://apt.izzysoft.de/fdroid/repo",
            cacheDir = appContext.cacheDir,
            httpClient = httpClient,
            json = json
        ),
        GitHubSource(httpClient = httpClient, json = json),
        GitLabSource(httpClient = httpClient, json = json),
        AptoideSource(httpClient = httpClient, json = json),
        ApkPureSource(httpClient = httpClient),
        ApkMirrorSource(httpClient = httpClient)
    )

    private val customRepoSources = ConcurrentHashMap<String, FDroidRepoSource>()

    val updateEngine = UpdateEngine(
        installedAppsRepo = installedAppsRepository,
        sources = sources,
        cacheDir = appContext.cacheDir,
        customFDroidSourceFactory = { repo -> customRepoSource(repo.url) }
    )

    /** Kept per URL, so the parsed index survives between scans. */
    private fun customRepoSource(url: String): FDroidRepoSource =
        customRepoSources.getOrPut(url) {
            FDroidRepoSource(
                sourceId = SourceId.FDROID,
                repoBaseUrl = url,
                cacheDir = appContext.cacheDir,
                httpClient = httpClient,
                json = json,
                cacheKey = "custom_" + url.encodeUtf8().sha256().hex().take(16)
            )
        }

    fun clearAllCaches() {
        customRepoSources.values.forEach { it.clearCache() }
        updateEngine.clearAllCaches()
    }

    val apkDownloader = ApkDownloader(
        httpClient = httpClient,
        cacheDir = appContext.cacheDir
    )

    val signatureVerifier = com.balalev.updroid.installer.SignatureVerifier(appContext)
    val shizukuInstaller = com.balalev.updroid.installer.ShizukuInstaller(appContext)
    val apkInstaller = ApkInstaller(appContext, signatureVerifier, shizukuInstaller)
    val workScheduler = UpdateWorkScheduler(appContext)
}
