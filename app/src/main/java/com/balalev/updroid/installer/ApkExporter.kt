package com.balalev.updroid.installer

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import com.balalev.updroid.R
import com.balalev.updroid.ui.LocalizedException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object ApkExporter {

    fun buildSafeFileName(appName: String, versionName: String, isSplitArchive: Boolean = false): String {
        val cleanName = appName.trim().replace(Regex("[^a-zA-Z0-9._-]+"), "_").trim('_').ifBlank { "app" }
        val cleanVer = versionName.trim().replace(Regex("[^a-zA-Z0-9._-]+"), "_").trim('_').ifBlank { "latest" }
        val ext = if (isSplitArchive) "apks" else "apk"
        return "${cleanName}-${cleanVer}.$ext"
    }

    suspend fun saveFileToDownloads(
        context: Context,
        sourceFile: File,
        displayName: String
    ): String = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val mimeType = if (displayName.endsWith(".apks", ignoreCase = true)) {
            "application/octet-stream"
        } else {
            "application/vnd.android.package-archive"
        }
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, displayName)
            put(MediaStore.Downloads.MIME_TYPE, mimeType)
            put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/UpDroid")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw LocalizedException(R.string.error_save_failed)
        try {
            resolver.openOutputStream(uri)?.use { out ->
                sourceFile.inputStream().use { input ->
                    input.copyTo(out)
                }
            } ?: throw LocalizedException(R.string.error_save_failed)
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            "Downloads/UpDroid/$displayName"
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
    }

    fun writeBundle(base: File, splits: List<File>, target: File) {
        ZipOutputStream(target.outputStream().buffered()).use { zip ->
            zip.setLevel(Deflater.NO_COMPRESSION) // APKs are already compressed
            for ((name, file) in listOf("base.apk" to base) + splits.map { it.name to it }) {
                zip.putNextEntry(ZipEntry(name))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    suspend fun exportInstalledAppApk(
        context: Context,
        packageName: String,
        appName: String,
        versionName: String
    ): String = withContext(Dispatchers.IO) {
        val appInfo = context.packageManager.getApplicationInfo(packageName, 0)
        val base = File(appInfo.sourceDir)
        val splits = appInfo.splitSourceDirs.orEmpty().map(::File)
        if (!base.canRead() || splits.any { !it.canRead() }) {
            throw LocalizedException(R.string.error_unreadable_apk)
        }
        val fileName = buildSafeFileName(appName, versionName, isSplitArchive = splits.isNotEmpty())
        if (splits.isEmpty()) {
            saveFileToDownloads(context, base, fileName)
        } else {
            // The base APK of a split app does not install without its splits.
            val bundle = File.createTempFile("export_", ".apks", context.cacheDir)
            try {
                writeBundle(base, splits, bundle)
                saveFileToDownloads(context, bundle, fileName)
            } finally {
                bundle.delete()
            }
        }
    }
}
