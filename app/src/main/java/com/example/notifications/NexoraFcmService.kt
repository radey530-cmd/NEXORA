package com.example.notifications

import com.example.NexoraApplication
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class NexoraFcmService : FirebaseMessagingService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onNewToken(token: String) {
        super.onNewToken(token)
        val app = applicationContext as? NexoraApplication ?: return
        serviceScope.launch {
            app.container.authRepository.updateFcmToken(token)
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val data = message.data
        val type = data["type"] ?: "message"
        val title = message.notification?.title ?: data["title"] ?: "NEXORA"
        val body = message.notification?.body ?: data["body"] ?: "New notification"

        when (type) {
            "call" -> {
                val callId = data["call_id"] ?: System.currentTimeMillis().toString()
                val isVideo = data["call_type"] == "video"
                NexoraNotificationHelper.showIncomingCallNotification(this, callId, title, isVideo)
            }
            "friend_request", "friend_accepted" -> {
                NexoraNotificationHelper.showSimpleNotification(
                    this,
                    NexoraNotificationHelper.CHANNEL_FRIENDS,
                    title,
                    body,
                    System.currentTimeMillis().toInt()
                )
            }
            "group_invite" -> {
                NexoraNotificationHelper.showSimpleNotification(
                    this,
                    NexoraNotificationHelper.CHANNEL_GROUPS,
                    title,
                    body,
                    System.currentTimeMillis().toInt()
                )
            }
            else -> {
                val convId = data["conversation_id"] ?: "default"
                NexoraNotificationHelper.showMessageNotification(this, convId, title, body)
            }
        }
    }
}
