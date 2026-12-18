package com.example

import android.app.Application
import androidx.work.Configuration
import com.example.di.NexoraContainer
import com.example.notifications.NexoraNotificationHelper
import com.example.workers.SyncOutboxWorker

class NexoraApplication : Application(), Configuration.Provider {
    lateinit var container: NexoraContainer
        private set

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().build()

    override fun onCreate() {
        super.onCreate()
        container = NexoraContainer(this)
        container.networkMonitor.startMonitoring()
        NexoraNotificationHelper.ensureChannels(this)
        SyncOutboxWorker.schedulePeriodic(this)
    }
}
