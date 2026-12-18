package com.example.workers

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Configuration
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.NexoraApplication
import java.util.concurrent.TimeUnit

/**
 * Doze-safe WorkManager worker that flushes Room offline outbox with exponential backoff,
 * delivers due scheduled messages, reconciles missed cloud messages, and removes expired messages.
 */
class SyncOutboxWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? NexoraApplication ?: return Result.failure()
        return runCatching {
            app.container.authRepository.restoreAndConnect()
            app.container.chatRepository.flushOutboxAndScheduled(forceIgnoreBackoff = false)
            app.container.chatRepository.recoverMissedMessagesForSyncedConversations()
            val remaining = app.container.database.messageDao().getPendingOutbox().size
            if (remaining > 0) Result.retry() else Result.success()
        }.getOrElse { Result.retry() }
    }

    companion object {
        private const val PERIODIC_WORK_NAME = "nexora_smart_outbox_sync"
        private const val IMMEDIATE_WORK_NAME = "nexora_outbox_retry_backoff"

        private fun ensureWorkManager(context: Context): WorkManager? {
            return runCatching {
                val appContext = context.applicationContext ?: context
                if (!WorkManager.isInitialized()) {
                    val config = (appContext as? Configuration.Provider)?.workManagerConfiguration
                        ?: Configuration.Builder().build()
                    WorkManager.initialize(appContext, config)
                }
                WorkManager.getInstance(appContext)
            }.getOrNull()
        }

        fun schedulePeriodic(context: Context) {
            val wm = ensureWorkManager(context) ?: return
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = PeriodicWorkRequestBuilder<SyncOutboxWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            wm.enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                req
            )
        }

        fun enqueueImmediateBackoffSync(context: Context) {
            val wm = ensureWorkManager(context) ?: return
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = OneTimeWorkRequestBuilder<SyncOutboxWorker>()
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
                .build()
            wm.enqueueUniqueWork(
                IMMEDIATE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                req
            )
        }
    }
}
