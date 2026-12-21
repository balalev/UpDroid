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
                } ?: entries.firstOrNull() ?: return null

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
