package com.balalev.updroid.installer

import android.content.Context
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelFileDescriptor
import com.balalev.updroid.R
import com.balalev.updroid.ui.LocalizedException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.shizuku.server.IRemoteProcess
import moe.shizuku.server.IShizukuService
import rikka.shizuku.Shizuku
import java.io.File
import java.io.InputStream
import java.util.zip.ZipFile

enum class ShizukuStatus {
    NOT_INSTALLED,
    NOT_RUNNING,
    PERMISSION_REQUIRED,
    READY
}

class ShizukuInstaller(private val context: Context) {

    fun getStatus(): ShizukuStatus {
        val binderAlive = try {
            Shizuku.pingBinder()
        } catch (_: Exception) {
            false
        }
        if (!binderAlive) {
            return if (isShizukuAppInstalled()) {
                ShizukuStatus.NOT_RUNNING
            } else {
                ShizukuStatus.NOT_INSTALLED
            }
        }
        val granted = try {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        } catch (_: Exception) {
            false
        }
        return if (granted) ShizukuStatus.READY else ShizukuStatus.PERMISSION_REQUIRED
    }

    fun isReady(): Boolean = getStatus() == ShizukuStatus.READY

    fun requestPermission(requestCode: Int = SHIZUKU_PERMISSION_REQUEST_CODE) {
        try {
            if (Shizuku.pingBinder() && !Shizuku.shouldShowRequestPermissionRationale()) {
                Shizuku.requestPermission(requestCode)
            } else if (Shizuku.pingBinder()) {
                Shizuku.requestPermission(requestCode)
            }
        } catch (_: Exception) {
        }
    }

    suspend fun installSilently(
        file: File,
        packageName: String
    ) = withContext(Dispatchers.IO) {
        val binder = Shizuku.getBinder()
            ?: throw LocalizedException(R.string.error_shizuku_unavailable)
        val service = IShizukuService.Stub.asInterface(binder)
            ?: throw LocalizedException(R.string.error_shizuku_unavailable)

        val isArchive = file.extension.equals("apks", ignoreCase = true) ||
            file.extension.equals("xapk", ignoreCase = true) ||
            file.extension.equals("zip", ignoreCase = true)

        if (isArchive) {
            installSplitArchive(service, file)
        } else {
            installSingleApk(service, file)
        }

        InstallEventBus.emit(
            InstallEvent(
                packageName = packageName,
                status = PackageInstaller.STATUS_SUCCESS,
                message = null
            )
        )
    }

    private fun installSingleApk(service: IShizukuService, apkFile: File) {
        val cmd = arrayOf(
            "pm", "install", "-r",
            "-i", context.packageName,
            "-S", apkFile.length().toString()
        )
        val result = apkFile.inputStream().use { input ->
            runShizukuProcess(service, cmd, stdinStream = input)
        }
        if (result.exitCode != 0 || !result.stdout.contains("Success", ignoreCase = true)) {
            val details = result.stderr.ifBlank { result.stdout }.trim()
            throw LocalizedException(R.string.error_shizuku_install, details.ifBlank { "exit ${result.exitCode}" })
        }
    }

    private fun installSplitArchive(service: IShizukuService, archiveFile: File) {
        val createRes = runShizukuProcess(
            service,
            arrayOf("pm", "install-create", "-r", "-i", context.packageName)
        )
        val sessionId = Regex("""\[(\d+)]""").find(createRes.stdout)?.groupValues?.getOrNull(1)
            ?: throw LocalizedException(R.string.error_shizuku_install, "${createRes.stdout} ${createRes.stderr}".trim())

        try {
            var apkCount = 0
            ZipFile(archiveFile).use { zip ->
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    if (!entry.isDirectory && entry.name.endsWith(".apk", ignoreCase = true)) {
                        val splitName = entry.name.substringAfterLast('/')
                        val bytes = zip.getInputStream(entry).use { it.readBytes() }
                        val writeCmd = arrayOf(
                            "pm", "install-write",
                            "-S", bytes.size.toString(),
                            sessionId, splitName, "-"
                        )
                        val writeRes = bytes.inputStream().use { input ->
                            runShizukuProcess(service, writeCmd, stdinStream = input)
                        }
                        if (writeRes.exitCode != 0) {
                            throw LocalizedException(
                                R.string.error_shizuku_install,
                                writeRes.stderr.ifBlank { writeRes.stdout }.trim()
                            )
                        }
                        apkCount++
                    }
                }
            }
            if (apkCount == 0) {
                throw LocalizedException(R.string.error_unreadable_apk)
            }

            val commitRes = runShizukuProcess(service, arrayOf("pm", "install-commit", sessionId))
            if (commitRes.exitCode != 0 || !commitRes.stdout.contains("Success", ignoreCase = true)) {
                val details = commitRes.stderr.ifBlank { commitRes.stdout }.trim()
                throw LocalizedException(R.string.error_shizuku_install, details.ifBlank { "exit ${commitRes.exitCode}" })
            }
        } catch (e: Exception) {
            try {
                runShizukuProcess(service, arrayOf("pm", "install-abandon", sessionId))
            } catch (_: Exception) {
            }
            throw e
        }
    }

    private data class ProcessResult(
        val exitCode: Int,
        val stdout: String,
        val stderr: String
    )

    private fun runShizukuProcess(
        service: IShizukuService,
        cmd: Array<String>,
        stdinStream: InputStream? = null
    ): ProcessResult {
        val process: IRemoteProcess = service.newProcess(cmd, null, null)
        try {
            if (stdinStream != null) {
                ParcelFileDescriptor.AutoCloseOutputStream(process.outputStream).use { out ->
                    stdinStream.copyTo(out, bufferSize = 64 * 1024)
                    out.flush()
                }
            } else {
                process.outputStream.close()
            }

            val stdout = ParcelFileDescriptor.AutoCloseInputStream(process.inputStream)
                .bufferedReader().use { it.readText() }
            val stderr = ParcelFileDescriptor.AutoCloseInputStream(process.errorStream)
                .bufferedReader().use { it.readText() }
            val exitCode = process.waitFor()
            return ProcessResult(exitCode = exitCode, stdout = stdout, stderr = stderr)
        } finally {
            try {
                process.destroy()
            } catch (_: Exception) {
            }
        }
    }

    private fun isShizukuAppInstalled(): Boolean {
        val pm = context.packageManager
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(
                    SHIZUKU_PACKAGE_NAME,
                    PackageManager.PackageInfoFlags.of(0L)
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(SHIZUKU_PACKAGE_NAME, 0)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    companion object {
        const val SHIZUKU_PACKAGE_NAME = "moe.shizuku.privileged.api"
        const val SHIZUKU_PERMISSION_REQUEST_CODE = 4201
    }
}
