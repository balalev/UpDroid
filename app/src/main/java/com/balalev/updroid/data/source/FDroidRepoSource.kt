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
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Locale

/**
 * @param cacheKey unique name of this repository's cached index. Every repository needs its own,
 * otherwise a small custom repository would overwrite the main F-Droid index.
 */
class FDroidRepoSource(
    override val sourceId: SourceId,
    private val repoBaseUrl: String,
    private val cacheDir: File,
    private val httpClient: OkHttpClient,
    private val json: Json,
    private val cacheKey: String = sourceId.name.lowercase()
) : AppSource {

    private val mutex = Mutex()
    @Volatile
    private var cachedIndex: FDroidIndexV2? = null
    private var cachedLanguage: String? = null
    private var lastLoadedAtMs: Long = 0L

    private val indexFile: File
        get() = File(File(cacheDir, "indices").apply { mkdirs() }, "${cacheKey}_index_v2.json")

    private val etagFile: File
        get() = File(File(cacheDir, "indices").apply { mkdirs() }, "${cacheKey}_index_v2.etag")

    override suspend fun checkUpdates(
        apps: List<InstalledApp>,
        context: SourceContext
    ): List<AppUpdate> = withContext(Dispatchers.IO) {
        val index = loadIndex(context.forceRefreshCache, context.reportFailure)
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
                updates += AppUpdate(
                    packageName = app.packageName,
                    appName = app.name,
                    currentVersionName = app.versionName,
                    currentVersionCode = app.versionCode,
                    newVersionName = remoteName,
                    newVersionCode = remoteCode,
                    sourceId = sourceId,
                    downloadUrl = repoUrl(bestVersion.file.name),
                    externalPageUrl = "${repoBaseUrl.trimEnd('/')}/../packages/${app.packageName}/",
                    changelog = bestVersion.whatsNew?.ifBlank { null },
                    iconUrl = pkg.metadata.icon?.ifBlank { null }?.let(::repoUrl),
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

        val index = loadIndex(forceRefresh = false, reportFailure = context.reportFailure)
        val lowerQuery = trimmed.lowercase()

        index.packages.entries
            .asSequence()
            .mapNotNull { (pkgName, pkg) ->
                val name = pkg.metadata.name?.ifBlank { null } ?: pkgName
                val summary = pkg.metadata.summary.orEmpty()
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

                score to SearchResult(
                    packageName = pkgName,
                    name = name,
                    summary = summary,
                    versionName = bestVersion.manifest.versionName,
                    versionCode = bestVersion.manifest.versionCode,
                    sourceId = sourceId,
                    downloadUrl = repoUrl(bestVersion.file.name),
                    externalPageUrl = "${repoBaseUrl.trimEnd('/')}/../packages/$pkgName/",
                    iconUrl = pkg.metadata.icon?.ifBlank { null }?.let(::repoUrl),
                    fileSizeBytes = bestVersion.file.size
                )
            }
            .sortedByDescending { it.first }
            .take(30)
            .map { it.second }
            .toList()
    }

    private fun repoUrl(path: String): String = "${repoBaseUrl.trimEnd('/')}/${path.trimStart('/')}"

    private fun selectBestVersion(
        pkg: FDroidPackage,
        deviceAbis: List<String>,
        sdkInt: Int,
        allowPreRelease: Boolean = true,
        requiredSignersSha256: Set<String> = emptySet()
    ): FDroidVersion? {
        return pkg.versions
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

    /**
     * Returns the newest index available. If refreshing fails but an older copy exists, that copy is
     * used and the failure is reported; without any copy the failure is thrown.
     */
    private suspend fun loadIndex(
        forceRefresh: Boolean,
        reportFailure: (Throwable) -> Unit
    ): FDroidIndexV2 = mutex.withLock {
        val now = System.currentTimeMillis()
        val language = Locale.getDefault().toLanguageTag()
        val memoryIndex = cachedIndex.takeIf { cachedLanguage == language }
        if (!forceRefresh && memoryIndex != null && now - lastLoadedAtMs < CACHE_TTL_MS) {
            return@withLock memoryIndex
        }

        val diskFresh = !forceRefresh && indexFile.exists() &&
            now - indexFile.lastModified() < CACHE_TTL_MS
        var changed = false
        var refreshed = diskFresh
        if (!diskFresh) {
            try {
                changed = refreshIndexFile(now)
                refreshed = true
            } catch (e: IOException) {
                if (!indexFile.exists()) throw e
                reportFailure(e)
            }
        }

        if (!changed && memoryIndex != null) {
            if (refreshed) lastLoadedAtMs = now
            return@withLock memoryIndex
        }

        // Release the previous index first: both copies would not fit into a small heap.
        cachedIndex = null
        val parsed = parseIndexFile()
        cachedIndex = parsed
        cachedLanguage = language
        lastLoadedAtMs = if (refreshed) now else 0L
        parsed
    }

    /** Downloads the index unless the server confirms the cached copy is current. Returns true if it changed. */
    private fun refreshIndexFile(now: Long): Boolean {
        val requestBuilder = Request.Builder()
            .url("${repoBaseUrl.trimEnd('/')}/index-v2.json")
            .header("User-Agent", "UpDroid/1.0 (Android)")
        if (indexFile.exists() && etagFile.exists()) {
            etagFile.readText().trim().takeIf { it.isNotBlank() }?.let {
                requestBuilder.header("If-None-Match", it)
            }
        }

        return httpClient.newCall(requestBuilder.build()).execute().use { response ->
            when {
                response.code == 304 && indexFile.exists() -> {
                    indexFile.setLastModified(now)
                    false
                }
                response.isSuccessful -> {
                    val tmpFile = File(indexFile.parentFile, "${indexFile.name}.tmp")
                    response.body.byteStream().use { input ->
                        tmpFile.outputStream().use { output -> input.copyTo(output, bufferSize = 64 * 1024) }
                    }
                    etagFile.delete()
                    Files.move(tmpFile.toPath(), indexFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
                    response.header("ETag")?.let(etagFile::writeText)
                    true
                }
                else -> throw SourceHttpException(response.code)
            }
        }
    }

    /** Streams the index from disk: the main F-Droid index is ~80 MB and must never be held as one String. */
    @OptIn(ExperimentalSerializationApi::class)
    private fun parseIndexFile(): FDroidIndexV2 = try {
        indexFile.inputStream().buffered(64 * 1024).use { json.decodeFromStream<FDroidIndexV2>(it) }
    } catch (e: SerializationException) {
        // A damaged copy must not be confirmed by its ETag forever.
        indexFile.delete()
        etagFile.delete()
        throw IOException("Invalid repository index", e)
    }

    fun clearCache() {
        cachedIndex = null
        lastLoadedAtMs = 0L
        indexFile.delete()
        etagFile.delete()
    }

    companion object {
        private const val CACHE_TTL_MS = 6L * 60L * 60L * 1000L // 6 hours
    }
}

/** Picks the text for the current app language, falling back to English. */
internal fun <T> Map<String, T>.localizedValue(locale: Locale = Locale.getDefault()): T? =
    this[locale.toLanguageTag()]
        ?: this[locale.language]
        ?: entries.firstOrNull { it.key.substringBefore('-') == locale.language }?.value
        ?: this["en-US"]
        ?: this["en"]
        ?: values.firstOrNull()

/** Keeps a single language of a localized map, so that the other translations can be collected right away. */
private object LocalizedStringSerializer : KSerializer<String> {
    private val delegate = MapSerializer(String.serializer(), String.serializer())
    override val descriptor: SerialDescriptor = delegate.descriptor
    override fun deserialize(decoder: Decoder): String = delegate.deserialize(decoder).localizedValue().orEmpty()
    override fun serialize(encoder: Encoder, value: String) = delegate.serialize(encoder, mapOf("en" to value))
}

private object LocalizedFileNameSerializer : KSerializer<String> {
    private val delegate = MapSerializer(String.serializer(), FDroidFile.serializer())
    override val descriptor: SerialDescriptor = delegate.descriptor
    override fun deserialize(decoder: Decoder): String =
        delegate.deserialize(decoder).localizedValue()?.name.orEmpty()

    override fun serialize(encoder: Encoder, value: String) =
        delegate.serialize(encoder, mapOf("en" to FDroidFile(value)))
}

/** Versions are keyed by file hash, which is not needed. */
private object VersionListSerializer : KSerializer<List<FDroidVersion>> {
    private val delegate = MapSerializer(String.serializer(), FDroidVersion.serializer())
    override val descriptor: SerialDescriptor = delegate.descriptor
    override fun deserialize(decoder: Decoder): List<FDroidVersion> = delegate.deserialize(decoder).values.toList()
    override fun serialize(encoder: Encoder, value: List<FDroidVersion>) =
        delegate.serialize(encoder, value.associateBy { it.file.name })
}

@Serializable
private data class FDroidIndexV2(
    val packages: Map<String, FDroidPackage> = emptyMap()
)

@Serializable
private data class FDroidPackage(
    val metadata: FDroidMetadata = FDroidMetadata(),
    @Serializable(with = VersionListSerializer::class)
    val versions: List<FDroidVersion> = emptyList()
)

@Serializable
private data class FDroidMetadata(
    @Serializable(with = LocalizedStringSerializer::class)
    val name: String? = null,
    @Serializable(with = LocalizedStringSerializer::class)
    val summary: String? = null,
    @Serializable(with = LocalizedFileNameSerializer::class)
    val icon: String? = null
)

@Serializable
private data class FDroidVersion(
    val file: FDroidFile,
    val manifest: FDroidManifest,
    @Serializable(with = LocalizedStringSerializer::class)
    val whatsNew: String? = null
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
