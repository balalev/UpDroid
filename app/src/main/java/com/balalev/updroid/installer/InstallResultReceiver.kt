package com.balalev.updroid.installer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

data class InstallEvent(
    val packageName: String,
    val status: Int,
    val message: String?
)

object InstallEventBus {
    private val _events = MutableSharedFlow<InstallEvent>(extraBufferCapacity = 32)
    val events: SharedFlow<InstallEvent> = _events.asSharedFlow()

    fun emit(event: InstallEvent) {
        _events.tryEmit(event)
    }
}

class InstallResultReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val packageName = intent.getStringExtra(EXTRA_TARGET_PACKAGE)
            ?: intent.getStringExtra(PackageInstaller.EXTRA_PACKAGE_NAME)
            ?: ""
        val statusMessage = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)

        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            val confirmIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_INTENT)
            }
            if (confirmIntent != null) {
                launchValidatedConfirmation(context, confirmIntent)
            }
        }

        InstallEventBus.emit(
            InstallEvent(
                packageName = packageName,
                status = status,
                message = statusMessage
            )
        )
    }

    private fun launchValidatedConfirmation(context: Context, confirmIntent: Intent) {
        val uriGrantMask = Intent.FLAG_GRANT_READ_URI_PERMISSION or
            Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
            Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
            Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
        if ((confirmIntent.flags and uriGrantMask) != 0) {
            return
        }

        confirmIntent.selector = null
        val target = confirmIntent.resolveActivity(context.packageManager) ?: return
        // Prevent redirection back into any private component of this app
        if (target.packageName == context.packageName) {
            return
        }

        confirmIntent.component = target
        confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(confirmIntent)
        } catch (_: Exception) {
        }
    }

    companion object {
        const val EXTRA_TARGET_PACKAGE = "com.balalev.updroid.EXTRA_TARGET_PACKAGE"
    }
}
