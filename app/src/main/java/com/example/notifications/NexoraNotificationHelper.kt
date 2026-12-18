package com.example.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import com.example.MainActivity
import com.example.R

object NexoraNotificationHelper {
    const val CHANNEL_MESSAGES = "nexora_messages"
    const val CHANNEL_CALLS = "nexora_calls"
    const val CHANNEL_FRIENDS = "nexora_friends"
    const val CHANNEL_GROUPS = "nexora_groups"
    const val CHANNEL_TRANSFERS = "nexora_transfers"
    const val CHANNEL_STATUS = "nexora_status"

    const val KEY_TEXT_REPLY = "key_nexora_reply"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val channels = listOf(
            NotificationChannel(CHANNEL_MESSAGES, "Messages", NotificationManager.IMPORTANCE_HIGH),
            NotificationChannel(CHANNEL_CALLS, "Voice & Video Calls", NotificationManager.IMPORTANCE_HIGH),
            NotificationChannel(CHANNEL_FRIENDS, "Friend Requests", NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel(CHANNEL_GROUPS, "Groups & Channels", NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel(CHANNEL_TRANSFERS, "Media Transfers", NotificationManager.IMPORTANCE_LOW),
            NotificationChannel(CHANNEL_STATUS, "NEXORA Sync Status", NotificationManager.IMPORTANCE_LOW)
        )
        nm.createNotificationChannels(channels)
    }

    fun showMessageNotification(
        context: Context,
        conversationId: String,
        senderName: String,
        messagePreview: String,
        notifId: Int = conversationId.hashCode()
    ) {
        ensureChannels(context)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("open_conversation_id", conversationId)
        }
        val openPending = PendingIntent.getActivity(
            context,
            notifId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val remoteInput = RemoteInput.Builder(KEY_TEXT_REPLY).setLabel("Reply…").build()
        val replyIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = NotificationActionReceiver.ACTION_REPLY
            putExtra("conversation_id", conversationId)
            putExtra("notif_id", notifId)
        }
        val replyPending = PendingIntent.getBroadcast(
            context,
            notifId + 1,
            replyIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        )

        val muteIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = NotificationActionReceiver.ACTION_MUTE
            putExtra("conversation_id", conversationId)
            putExtra("notif_id", notifId)
        }
        val mutePending = PendingIntent.getBroadcast(
            context,
            notifId + 2,
            muteIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_MESSAGES)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(senderName)
            .setContentText(messagePreview)
            .setAutoCancel(true)
            .setContentIntent(openPending)
            .addAction(
                NotificationCompat.Action.Builder(0, "Reply", replyPending)
                    .addRemoteInput(remoteInput)
                    .build()
            )
            .addAction(0, "Mute", mutePending)

        runCatching { NotificationManagerCompat.from(context).notify(notifId, builder.build()) }
    }

    fun showIncomingCallNotification(
        context: Context,
        callId: String,
        callerName: String,
        isVideo: Boolean
    ) {
        ensureChannels(context)
        val fullScreenIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("incoming_call_id", callId)
        }
        val fullScreenPending = PendingIntent.getActivity(
            context,
            callId.hashCode(),
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notif = NotificationCompat.Builder(context, CHANNEL_CALLS)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(callerName)
            .setContentText(if (isVideo) "Incoming NEXORA Video Call" else "Incoming NEXORA Voice Call")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setFullScreenIntent(fullScreenPending, true)
            .setAutoCancel(true)
            .build()

        runCatching { NotificationManagerCompat.from(context).notify(callId.hashCode(), notif) }
    }

    fun showSimpleNotification(context: Context, channelId: String, title: String, body: String, id: Int) {
        ensureChannels(context)
        val openIntent = Intent(context, MainActivity::class.java)
        val pending = PendingIntent.getActivity(
            context,
            id,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(id, notif) }
    }
}
