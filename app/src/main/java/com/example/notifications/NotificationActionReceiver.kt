package com.example.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import com.example.NexoraApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class NotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val convId = intent.getStringExtra("conversation_id") ?: return
        val notifId = intent.getIntExtra("notif_id", convId.hashCode())
        val app = context.applicationContext as? NexoraApplication ?: return
        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (intent.action) {
                    ACTION_REPLY -> {
                        val replyText = RemoteInput.getResultsFromIntent(intent)
                            ?.getCharSequence(NexoraNotificationHelper.KEY_TEXT_REPLY)
                            ?.toString()
                            ?.trim()
                        if (!replyText.isNullOrBlank()) {
                            app.container.chatRepository.sendMessage(convId, replyText)
                            NotificationManagerCompat.from(context).cancel(notifId)
                        }
                    }
                    ACTION_MUTE -> {
                        app.container.chatRepository.toggleMuteConversation(convId, true)
                        NotificationManagerCompat.from(context).cancel(notifId)
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_REPLY = "com.example.notifications.ACTION_REPLY"
        const val ACTION_MUTE = "com.example.notifications.ACTION_MUTE"
    }
}
