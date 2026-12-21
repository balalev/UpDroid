package com.balalev.updroid.installer

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import com.balalev.updroid.R
import com.balalev.updroid.ui.LocalizedException
import kotlin.coroutines.coroutineContext

class ApkDownloader(
    private val httpClient: OkHttpClient,
    private val cacheDir: File
) {

    suspend fun download(
        url: String,
        packageName: String,
        isSplitArchive: Boolean = false,
        onProgress: (progress: Float, bytesRead: Long, totalBytes: Long) -> Unit
    ): File = withContext(Dispatchers.IO) {
        val apkDir = File(cacheDir, "apks").apply { mkdirs() }
        val ext = if (isSplitArchive || url.endsWith(".apks", true) || url.endsWith(".xapk", true)) {
            "apks"
        } else {
            "apk"
        }
        val safeName = packageName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val targetFile = File(apkDir, "${safeName}_${System.currentTimeMillis()}.$ext")

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "UpDroid/1.0 (Android)")
            .build()

        try {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw LocalizedException(R.string.error_download_http, response.code)
                }

                val contentType = response.header("Content-Type").orEmpty()
                if (contentType.contains("text/html", ignoreCase = true)) {
                    throw LocalizedException(R.string.error_not_apk)
                }

                val body = response.body
                val totalBytes = body.contentLength()
                var bytesRead = 0L
                var lastEmitTime = 0L

                body.byteStream().use { input ->
                    targetFile.outputStream().use { output ->
                        val buffer = ByteArray(32 * 1024)
                        while (true) {
                            coroutineContext.ensureActive()
                            val count = input.read(buffer)
                            if (count == -1) break
                            output.write(buffer, 0, count)
                            bytesRead += count

                            val now = System.currentTimeMillis()
                            if (now - lastEmitTime >= 80L || (totalBytes > 0 && bytesRead == totalBytes)) {
                                lastEmitTime = now
                                val progress = if (totalBytes > 0L) {
                                    (bytesRead.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                                } else {
                                    -1f
                                }
                                onProgress(progress, bytesRead, totalBytes)
                            }
                        }
                    }
                }
            }
        } catch (e: Throwable) {
            targetFile.delete() // also when cancelled
            throw e
        }
        targetFile
    }
}
