package com.balalev.updroid.installer

import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.SigningInfo
import android.os.Build
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.zip.ZipFile

sealed interface SignatureCheckResult {
    data object Match : SignatureCheckResult
    data object NewInstall : SignatureCheckResult
    data class Mismatch(val installedSha256: String, val apkSha256: String) : SignatureCheckResult
    data object Unknown : SignatureCheckResult
}

class SignatureMismatchException(
    val installedSha256: String,
    val apkSha256: String
) : IOException("APK signing certificate mismatch")

class SignatureVerifier(private val context: Context) {

    fun getInstalledSha256(packageName: String): Set<String> {
        val pm = context.packageManager
        val pkgInfo = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(
                    packageName,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            }
        } catch (_: Exception) {
            return emptySet()
        }
        return extractSha256Set(pkgInfo.signingInfo)
    }

    fun getArchiveSha256(file: File): Set<String> {
        val pm = context.packageManager
        val isArchive = file.extension.equals("apks", true) ||
            file.extension.equals("xapk", true) ||
            file.extension.equals("zip", true)

        val apkToInspect: File
        var tempExtracted: File? = null

        if (isArchive) {
            tempExtracted = extractPrimaryApkForVerification(file) ?: return emptySet()
            apkToInspect = tempExtracted
        } else {
            apkToInspect = file
        }

        return try {
            val archiveInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(
                    apkToInspect.absolutePath,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(apkToInspect.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
            }
            extractSha256Set(archiveInfo?.signingInfo)
        } catch (_: Exception) {
            emptySet()
        } finally {
            try {
                tempExtracted?.delete()
            } catch (_: Exception) {
            }
        }
    }

    /** Package name inside an APK or a split bundle, or null if it cannot be read. */
    fun getArchivePackageName(file: File): String? {
        val isArchive = !file.extension.equals("apk", true)
        val apk = if (isArchive) extractPrimaryApkForVerification(file) ?: return null else file
        return try {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageArchiveInfo(apk.absolutePath, 0)?.packageName
        } finally {
            if (isArchive) apk.delete()
        }
    }

    fun verifyBeforeInstall(packageName: String, file: File): SignatureCheckResult {
        if (!packageName.contains('.')) return SignatureCheckResult.NewInstall

        val installedHashes = getInstalledSha256(packageName)
        if (installedHashes.isEmpty()) return SignatureCheckResult.NewInstall

        val archiveHashes = getArchiveSha256(file)
        if (archiveHashes.isEmpty()) return SignatureCheckResult.Unknown

        return if (installedHashes.any { it in archiveHashes }) {
            SignatureCheckResult.Match
        } else {
            SignatureCheckResult.Mismatch(
                installedSha256 = installedHashes.first(),
                apkSha256 = archiveHashes.first()
            )
        }
    }

    private fun extractPrimaryApkForVerification(archiveFile: File): File? {
        return try {
            ZipFile(archiveFile).use { zip ->
                val entries = zip.entries().toList()
                    .filter { !it.isDirectory && it.name.endsWith(".apk", ignoreCase = true) }
                val baseEntry = entries.firstOrNull {
                    it.name.substringAfterLast('/').equals("base.apk", ignoreCase = true)
                } ?: entries.filterNot { isConfigSplit(it.name) }.maxByOrNull { it.size }
                    ?: entries.firstOrNull() ?: return null

                val tmp = File.createTempFile("sig_verify_", ".apk", context.cacheDir)
                zip.getInputStream(baseEntry).use { input ->
                    tmp.outputStream().use { out -> input.copyTo(out) }
                }
                tmp
            }
        } catch (_: Exception) {
            null
        }
    }

    /** Splits such as "config.arm64_v8a.apk" or "split_config.hu.apk" cannot be parsed on their own. */
    private fun isConfigSplit(entryName: String): Boolean {
        val name = entryName.substringAfterLast('/').lowercase()
        return name.startsWith("config.") || name.startsWith("split_")
    }

    private fun extractSha256Set(signingInfo: SigningInfo?): Set<String> {
        if (signingInfo == null) return emptySet()
        val signatures = if (signingInfo.hasMultipleSigners()) {
            signingInfo.apkContentsSigners
        } else {
            signingInfo.signingCertificateHistory
        } ?: return emptySet()

        val digest = MessageDigest.getInstance("SHA-256")
        return signatures.map { sig ->
            digest.reset()
            digest.digest(sig.toByteArray()).joinToString(":") { "%02X".format(it) }
        }.toSet()
    }
}
