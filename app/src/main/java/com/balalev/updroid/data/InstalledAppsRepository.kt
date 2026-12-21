package com.balalev.updroid.data

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.SigningInfo
import android.os.Build
import com.balalev.updroid.domain.model.InstalledApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.MessageDigest

interface InstalledAppsProvider {
    suspend fun getInstalledApps(includeSystemApps: Boolean): List<InstalledApp>
    fun getDeviceAbis(): List<String>
}

class InstalledAppsRepository(private val context: Context) : InstalledAppsProvider {

    override suspend fun getInstalledApps(includeSystemApps: Boolean): List<InstalledApp> =
        withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val flags = PackageManager.GET_SIGNING_CERTIFICATES.toLong()
            val packages = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(flags))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledPackages(PackageManager.GET_SIGNING_CERTIFICATES)
            }

            val sha1Digest = MessageDigest.getInstance("SHA-1")
            val sha256Digest = MessageDigest.getInstance("SHA-256")

            packages.mapNotNull { pkgInfo ->
                val appInfo = pkgInfo.applicationInfo ?: return@mapNotNull null
                val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                    (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0

                if (!includeSystemApps && isSystem) return@mapNotNull null

                val label = runCatching {
                    pm.getApplicationLabel(appInfo).toString()
                }.getOrDefault(pkgInfo.packageName)

                val installer = runCatching {
                    pm.getInstallSourceInfo(pkgInfo.packageName).installingPackageName
                }.getOrNull()

                val (sha1Set, sha256Set) = extractFingerprints(
                    pkgInfo.signingInfo,
                    sha1Digest,
                    sha256Digest
                )

                InstalledApp(
                    packageName = pkgInfo.packageName,
                    name = label,
                    versionName = pkgInfo.versionName ?: "0",
                    versionCode = pkgInfo.longVersionCode,
                    isSystemApp = isSystem,
                    installerPackage = installer,
                    lastUpdateTime = pkgInfo.lastUpdateTime,
                    signingSha1 = sha1Set,
                    signingSha256 = sha256Set
                )
            }.sortedBy { it.name.lowercase() }
        }

    private fun extractFingerprints(
        signingInfo: SigningInfo?,
        sha1Digest: MessageDigest,
        sha256Digest: MessageDigest
    ): Pair<Set<String>, Set<String>> {
        if (signingInfo == null) return emptySet<String>() to emptySet()
        val signatures = if (signingInfo.hasMultipleSigners()) {
            signingInfo.apkContentsSigners
        } else {
            signingInfo.signingCertificateHistory
        } ?: return emptySet<String>() to emptySet()

        val sha1Set = mutableSetOf<String>()
        val sha256Set = mutableSetOf<String>()
        for (sig in signatures) {
            val bytes = sig.toByteArray()
            sha1Digest.reset()
            sha1Set += sha1Digest.digest(bytes).joinToString("") { "%02X".format(it) }
            sha256Digest.reset()
            sha256Set += sha256Digest.digest(bytes).joinToString("") { "%02X".format(it) }
        }
        return sha1Set to sha256Set
    }

    override fun getDeviceAbis(): List<String> = Build.SUPPORTED_ABIS.toList()
}
