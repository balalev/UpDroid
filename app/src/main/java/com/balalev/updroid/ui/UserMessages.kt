package com.balalev.updroid.ui

import android.content.Context
import androidx.annotation.StringRes
import com.balalev.updroid.R
import com.balalev.updroid.data.source.SourceHttpException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/** An error with a translated explanation for the user. */
class LocalizedException(
    @param:StringRes val messageRes: Int,
    vararg val args: Any
) : IOException()

fun Throwable.userMessage(context: Context): String = when (this) {
    is LocalizedException -> context.getString(messageRes, *args)
    is SourceHttpException -> context.getString(R.string.error_download_http, code)
    is UnknownHostException, is ConnectException, is SocketTimeoutException ->
        context.getString(R.string.error_network)
    else -> localizedMessage ?: context.getString(R.string.error_unknown)
}
