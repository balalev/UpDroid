package com.balalev.updroid

import android.app.Application
import com.balalev.updroid.worker.NotificationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class UpDroidApplication : Application() {

    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        NotificationHelper.ensureChannels(this)

        appScope.launch {
            val settings = container.preferencesRepository.settingsFlow.first()
            container.workScheduler.schedule(
                interval = settings.backgroundInterval,
                wifiOnly = settings.wifiOnlyBackground,
                requireCharging = settings.useShizuku && settings.autoUpdateWithShizuku
            )
        }
    }
}
