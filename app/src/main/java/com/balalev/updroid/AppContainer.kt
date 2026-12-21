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

    val updateEngine = UpdateEngine(
        installedAppsRepo = installedAppsRepository,
        sources = sources,
        cacheDir = appContext.cacheDir,
        customFDroidSourceFactory = { repo ->
            FDroidRepoSource(
                sourceId = SourceId.FDROID,
                repoBaseUrl = repo.url,
                cacheDir = appContext.cacheDir,
                httpClient = httpClient,
                json = json
            )
        }
    )

    val apkDownloader = ApkDownloader(
        httpClient = httpClient,
        cacheDir = appContext.cacheDir
    )

    val signatureVerifier = com.balalev.updroid.installer.SignatureVerifier(appContext)
    val shizukuInstaller = com.balalev.updroid.installer.ShizukuInstaller(appContext)
    val apkInstaller = ApkInstaller(appContext, signatureVerifier, shizukuInstaller)
    val workScheduler = UpdateWorkScheduler(appContext)
}
