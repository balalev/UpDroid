package com.balalev.updroid.installer

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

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
            ?: throw IOException("Could not create Downloads entry")
        try {
            resolver.openOutputStream(uri)?.use { out ->
                sourceFile.inputStream().use { input ->
                    input.copyTo(out)
                }
            } ?: throw IOException("Could not open output stream")
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            "Downloads/UpDroid/$displayName"
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
    }

    suspend fun exportInstalledAppApk(
        context: Context,
        packageName: String,
        appName: String,
        versionName: String
    ): String = withContext(Dispatchers.IO) {
        val appInfo = context.packageManager.getApplicationInfo(packageName, 0)
        val sourceFile = File(appInfo.sourceDir)
        if (!sourceFile.exists() || !sourceFile.canRead()) {
            throw IOException("Base APK is not readable for $packageName")
        }
        val fileName = buildSafeFileName(appName, versionName, isSplitArchive = false)
        saveFileToDownloads(context, sourceFile, fileName)
    }
}
