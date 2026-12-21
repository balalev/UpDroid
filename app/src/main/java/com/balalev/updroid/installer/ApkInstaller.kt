package com.balalev.updroid.installer

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import com.balalev.updroid.R
import com.balalev.updroid.ui.LocalizedException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipFile

class ApkInstaller(
    private val context: Context,
    private val signatureVerifier: SignatureVerifier,
    private val shizukuInstaller: ShizukuInstaller
) {

    fun canRequestPackageInstalls(): Boolean {
        return context.packageManager.canRequestPackageInstalls()
    }

    fun isShizukuReady(): Boolean = shizukuInstaller.isReady()

    /**
     * @param packageName the expected package, or "owner/repo" if the source does not know it. It also
     * identifies the installation in [InstallEventBus].
     */
    suspend fun installApkFile(
        file: File,
        packageName: String,
        useShizuku: Boolean = false
    ) = withContext(Dispatchers.IO) {
        if (!file.exists() || file.length() == 0L) {
            throw LocalizedException(R.string.error_unreadable_apk)
        }

        val actualPackage = signatureVerifier.getArchivePackageName(file)
        if (actualPackage == null) {
            file.delete()
            throw LocalizedException(R.string.error_unreadable_apk)
        }
        val isKnownPackage = '/' !in packageName
        if (isKnownPackage && actualPackage != packageName) {
            file.delete()
            throw LocalizedException(R.string.error_package_mismatch, packageName, actualPackage)
        }

        // Verify signing certificate before committing an update
        when (val sigResult = signatureVerifier.verifyBeforeInstall(actualPackage, file)) {
            is SignatureCheckResult.Mismatch -> {
                try {
                    file.delete()
                } catch (_: Exception) {
                }
                throw SignatureMismatchException(
                    installedSha256 = sigResult.installedSha256,
                    apkSha256 = sigResult.apkSha256
                )
            }
            else -> Unit
        }

        // Prefer Shizuku silent install if enabled and ready
        if (useShizuku && shizukuInstaller.isReady()) {
            try {
                shizukuInstaller.installSilently(file, packageName)
                return@withContext
            } finally {
                try {
                    file.delete()
                } catch (_: Exception) {
                }
            }
        }

        val packageInstaller = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            setAppPackageName(actualPackage)
        }

        val sessionId = packageInstaller.createSession(params)
        var session: PackageInstaller.Session? = null
        try {
            session = packageInstaller.openSession(sessionId)

            val isArchive = file.extension.equals("apks", ignoreCase = true) ||
                file.extension.equals("xapk", ignoreCase = true) ||
                file.extension.equals("zip", ignoreCase = true)

            if (isArchive) {
                writeSplitArchiveToSession(file, session)
            } else {
                writeSingleApkToSession(file, session)
            }

            val callbackIntent = Intent(context, InstallResultReceiver::class.java).apply {
                putExtra(InstallResultReceiver.EXTRA_TARGET_PACKAGE, packageName)
            }
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                sessionId,
                callbackIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            )
            session.commit(pendingIntent.intentSender)
        } catch (e: Exception) {
            session?.abandon()
            throw e
        } finally {
            session?.close()
            try {
                file.delete()
            } catch (_: Exception) {
            }
        }
    }

    private fun writeSingleApkToSession(file: File, session: PackageInstaller.Session) {
        session.openWrite("base.apk", 0, file.length()).use { out ->
            file.inputStream().use { input ->
                input.copyTo(out, bufferSize = 64 * 1024)
            }
            session.fsync(out)
        }
    }

    private fun writeSplitArchiveToSession(archiveFile: File, session: PackageInstaller.Session) {
        var apkCount = 0
        ZipFile(archiveFile).use { zip ->
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                if (!entry.isDirectory && entry.name.endsWith(".apk", ignoreCase = true)) {
                    val splitName = entry.name.substringAfterLast('/')
                    val size = if (entry.size > 0) entry.size else -1L
                    session.openWrite(splitName, 0, size).use { out ->
                        zip.getInputStream(entry).use { input ->
                            input.copyTo(out, bufferSize = 64 * 1024)
                        }
                        session.fsync(out)
                    }
                    apkCount++
                }
            }
        }
        if (apkCount == 0) {
            throw LocalizedException(R.string.error_unreadable_apk)
        }
    }
}
