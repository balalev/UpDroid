package com.balalev.updroid.data.source

import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

/** The source answered, but refused or failed to serve the request (blocked, rate limited, server error). */
class SourceHttpException(val code: Int) : IOException("HTTP $code")

internal data class SourcePage(val finalUrl: String, val body: String)

/**
 * Runs a GET request. Returns null when the source simply does not know the resource (404 and similar),
 * and throws [IOException] when the source could not be checked at all, so that a network failure
 * is never mistaken for "no update available".
 */
internal fun OkHttpClient.fetchPage(request: Request): SourcePage? =
    newCall(request).execute().use { response ->
        when {
            response.isSuccessful -> SourcePage(response.request.url.toString(), response.body.string())
            isMissing(response.code) -> null
            else -> throw SourceHttpException(response.code)
        }
    }

private fun isMissing(code: Int): Boolean =
    code in 400..499 && code !in setOf(401, 403, 407, 408, 429)

/** Reports an I/O failure to the engine and continues with the remaining apps of the source. */
internal inline fun <T> SourceContext.reporting(block: () -> T?): T? =
    try {
        block()
    } catch (e: IOException) {
        reportFailure(e)
        null
    }
