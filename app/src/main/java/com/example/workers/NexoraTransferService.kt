package com.example.workers

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.R
import com.example.notifications.NexoraNotificationHelper

/**
 * Typed dataSync Foreground Service started ONLY during active media uploads/downloads.
 */
class NexoraTransferService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        val title = intent?.getStringExtra(EXTRA_TITLE) ?: "Transferring encrypted media…"
        NexoraNotificationHelper.ensureChannels(this)
        val notif = NotificationCompat.Builder(this, NexoraNotificationHelper.CHANNEL_TRANSFERS)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("NEXORA Media Transfer")
            .setContentText(title)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIF_ID, notif)
        }
        return START_NOT_STICKY
    }

    companion object {
        const val ACTION_STOP = "com.example.workers.STOP_TRANSFER"
        const val EXTRA_TITLE = "transfer_title"
        private const val NOTIF_ID = 4301
    }
}
