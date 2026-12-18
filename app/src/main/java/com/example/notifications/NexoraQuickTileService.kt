package com.example.notifications

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.example.workers.SyncOutboxWorker

/**
 * Live Quick Settings Tile in notification shade: toggles NEXORA sync/availability and dispatches WorkManager sync.
 */
class NexoraQuickTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            state = Tile.STATE_ACTIVE
            label = "NEXORA"
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        val tile = qsTile ?: return
        val nextActive = tile.state != Tile.STATE_ACTIVE
        tile.state = if (nextActive) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = if (nextActive) "NEXORA Sync" else "NEXORA Paused"
        tile.updateTile()

        if (nextActive) {
            WorkManager.getInstance(applicationContext)
                .enqueue(OneTimeWorkRequestBuilder<SyncOutboxWorker>().build())
        }
    }
}
