package com.balalev.updroid.data.source

import com.balalev.updroid.domain.VersionComparator
import com.balalev.updroid.domain.model.AppUpdate
import com.balalev.updroid.domain.model.InstalledApp
import com.balalev.updroid.domain.model.SearchResult
import com.balalev.updroid.domain.model.SourceId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File

class FDroidRepoSource(
    override val sourceId: SourceId,
    private val repoBaseUrl: String,
    private val cacheDir: File,
    private val httpClient: OkHttpClient,
    private val json: Json
) : AppSource {

    private val mutex = Mutex()
    @Volatile
    private var cachedIndex: FDroidIndexV2? = null
    private var lastLoadedAtMs: Long = 0L

    private val indexFile: File
        get() = File(File(cacheDir, "indices").apply { mkdirs() }, "${sourceId.name.lowercase()}_index_v2.json")

    private val etagFile: File
        get() = File(File(cacheDir, "indices").apply { mkdirs() }, "${sourceId.name.lowercase()}_index_v2.etag")

    override suspend fun checkUpdates(
        apps: List<InstalledApp>,
        context: SourceContext
    ): List<AppUpdate> = withContext(Dispatchers.IO) {
        val index = loadIndex(forceRefresh = context.forceRefreshCache) ?: return@withContext emptyList()
        val updates = mutableListOf<AppUpdate>()

        for (app in apps) {
            val pkg = index.packages[app.packageName] ?: continue
            val allowPreRelease = context.includePreReleases ||
                VersionComparator.isPreRelease(app.versionName, app.name)
            val bestVersion = selectBestVersion(
                pkg = pkg,
                deviceAbis = context.deviceAbis,
                sdkInt = context.sdkInt,
                allowPreRelease = allowPreRelease,
                requiredSignersSha256 = app.signingSha256
            ) ?: continue
            val remoteCode = bestVersion.manifest.versionCode
            val remoteName = bestVersion.manifest.versionName

            if (VersionComparator.isNewer(app.versionCode, app.versionName, remoteCode, remoteName)) {
                val apkPath = bestVersion.file.name.trimStart('/')
                val downloadUrl = "${repoBaseUrl.trimEnd('/')}/$apkPath"
                val iconPath = pkg.metadata.icon?.localizedValue()?.name?.trimStart('/')
                val iconUrl = iconPath?.let { "${repoBaseUrl.trimEnd('/')}/$it" }

                updates += AppUpdate(
                    packageName = app.packageName,
                    appName = app.name,
                    currentVersionName = app.versionName,
                    currentVersionCode = app.versionCode,
                    newVersionName = remoteName,
                    newVersionCode = remoteCode,
                    sourceId = sourceId,
                    downloadUrl = downloadUrl,
                    externalPageUrl = "${repoBaseUrl.trimEnd('/')}/../packages/${app.packageName}/",
                    changelog = bestVersion.whatsNew?.localizedValue(),
                    iconUrl = iconUrl,
                    fileSizeBytes = bestVersion.file.size
                )
            }
        }
        updates
    }

    override suspend fun search(
        query: String,
        context: SourceContext
    ): List<SearchResult> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.length < 2) return@withContext emptyList()

        val index = loadIndex(forceRefresh = false) ?: return@withContext emptyList()
        val lowerQuery = trimmed.lowercase()

        index.packages.entries
            .asSequence()
            .mapNotNull { (pkgName, pkg) ->
                val name = pkg.metadata.name?.localizedValue() ?: pkgName
                val summary = pkg.metadata.summary?.localizedValue().orEmpty()
                val score = when {
                    name.equals(lowerQuery, ignoreCase = true) -> 100
                    pkgName.equals(lowerQuery, ignoreCase = true) -> 95
                    name.lowercase().startsWith(lowerQuery) -> 80
                    name.lowercase().contains(lowerQuery) -> 60
                    pkgName.lowercase().contains(lowerQuery) -> 45
                    summary.lowercase().contains(lowerQuery) -> 30
                    else -> 0
                }
                if (score == 0) return@mapNotNull null

                val bestVersion = selectBestVersion(pkg, context.deviceAbis, context.sdkInt)
                    ?: return@mapNotNull null
                val apkPath = bestVersion.file.name.trimStart('/')
                val iconPath = pkg.metadata.icon?.localizedValue()?.name?.trimStart('/')

                score to SearchResult(
                    packageName = pkgName,
                    name = name,
                    summary = summary,
                    versionName = bestVersion.manifest.versionName,
                    versionCode = bestVersion.manifest.versionCode,
                    sourceId = sourceId,
                    downloadUrl = "${repoBaseUrl.trimEnd('/')}/$apkPath",
                    externalPageUrl = "${repoBaseUrl.trimEnd('/')}/../packages/$pkgName/",
                    iconUrl = iconPath?.let { "${repoBaseUrl.trimEnd('/')}/$it" },
                    fileSizeBytes = bestVersion.file.size
                )
            }
            .sortedByDescending { it.first }
            .take(30)
            .map { it.second }
            .toList()
    }

    private fun selectBestVersion(
        pkg: FDroidPackage,
        deviceAbis: List<String>,
        sdkInt: Int,
        allowPreRelease: Boolean = true,
        requiredSignersSha256: Set<String> = emptySet()
    ): FDroidVersion? {
        return pkg.versions.values
            .filter { version ->
                val minSdk = version.manifest.usesSdk?.minSdkVersion ?: 1
                val abis = version.manifest.nativecode
                val abiCompatible = abis.isEmpty() || abis.any { it in deviceAbis }
                val releaseAllowed = allowPreRelease || !VersionComparator.isPreRelease(version.manifest.versionName)
                val remoteSigners = version.manifest.signer?.sha256.orEmpty()
                    .map { it.replace(":", "").uppercase() }
                val signerMatches = requiredSignersSha256.isEmpty() ||
                    remoteSigners.isEmpty() ||
                    remoteSigners.any { it in requiredSignersSha256 }
                minSdk <= sdkInt && abiCompatible && releaseAllowed && signerMatches
            }
            .maxByOrNull { it.manifest.versionCode }
    }

    private suspend fun loadIndex(forceRefresh: Boolean): FDroidIndexV2? = mutex.withLock {
        val now = System.currentTimeMillis()
        val memCacheValid = !forceRefresh && cachedIndex != null && (now - lastLoadedAtMs) < CACHE_TTL_MS
        if (memCacheValid) return cachedIndex

        val diskCacheFresh = !forceRefresh && indexFile.exists() && (now - indexFile.lastModified()) < CACHE_TTL_MS
        if (diskCacheFresh) {
            val parsed = parseIndexFile(indexFile)
            if (parsed != null) {
                cachedIndex = parsed
                lastLoadedAtMs = now
                return parsed
            }
        }

        // Fetch index-v2.json with conditional ETag support
        val url = "${repoBaseUrl.trimEnd('/')}/index-v2.json"
        val requestBuilder = Request.Builder()
            .url(url)
            .header("User-Agent", "UpDroid/1.0 (Android)")

        if (!forceRefresh && indexFile.exists() && etagFile.exists()) {
            val savedEtag = runCatching { etagFile.readText().trim() }.getOrNull()
            if (!savedEtag.isNullOrBlank()) {
                requestBuilder.header("If-None-Match", savedEtag)
            }
        }

        val downloaded = runCatching {
            httpClient.newCall(requestBuilder.build()).execute().use { response ->
                when {
                    response.code == 304 && indexFile.exists() -> {
                        indexFile.setLastModified(now)
                        true
                    }
                    response.isSuccessful -> {
                        val body = response.body
                        val tmpFile = File(indexFile.parentFile, "${indexFile.name}.tmp")
                        body.byteStream().use { input ->
                            tmpFile.outputStream().use { output ->
                                input.copyTo(output, bufferSize = 64 * 1024)
                            }
                        }
                        if (tmpFile.exists()) {
                            tmpFile.renameTo(indexFile)
                        }
                        response.header("ETag")?.let { etag ->
                            try {
                                etagFile.writeText(etag)
                            } catch (_: Exception) {
                            }
                        }
                        true
                    }
                    else -> false
                }
            }
        }.getOrDefault(false)

        if (downloaded || indexFile.exists()) {
            val parsed = parseIndexFile(indexFile)
            if (parsed != null) {
                cachedIndex = parsed
                lastLoadedAtMs = now
                return parsed
            }
        }
        cachedIndex
    }

    private fun parseIndexFile(file: File): FDroidIndexV2? {
        return runCatching {
            json.decodeFromString<FDroidIndexV2>(file.readText())
        }.getOrNull()
    }

    fun clearCache() {
        cachedIndex = null
        lastLoadedAtMs = 0L
        try {
            indexFile.delete()
            etagFile.delete()
        } catch (_: Exception) {
        }
    }

    companion object {
        private const val CACHE_TTL_MS = 6L * 60L * 60L * 1000L // 6 hours
    }
}

private fun <T> Map<String, T>.localizedValue(): T? {
    return this["hu"] ?: this["hu-HU"] ?: this["en-US"] ?: this["en"] ?: values.firstOrNull()
}

@Serializable
private data class FDroidIndexV2(
    val packages: Map<String, FDroidPackage> = emptyMap()
)

@Serializable
private data class FDroidPackage(
    val metadata: FDroidMetadata = FDroidMetadata(),
    val versions: Map<String, FDroidVersion> = emptyMap()
)

@Serializable
private data class FDroidMetadata(
    val name: Map<String, String>? = null,
    val summary: Map<String, String>? = null,
    val icon: Map<String, FDroidFile>? = null
)

@Serializable
private data class FDroidVersion(
    val file: FDroidFile,
    val manifest: FDroidManifest,
    val whatsNew: Map<String, String>? = null
)

@Serializable
private data class FDroidFile(
    val name: String,
    val size: Long? = null
)

@Serializable
private data class FDroidManifest(
    val versionName: String = "",
    val versionCode: Long = 0L,
    val usesSdk: FDroidUsesSdk? = null,
    val nativecode: List<String> = emptyList(),
    val signer: FDroidSigner? = null
)

@Serializable
private data class FDroidSigner(
    val sha256: List<String> = emptyList()
)

@Serializable
private data class FDroidUsesSdk(
    val minSdkVersion: Int = 1
)
