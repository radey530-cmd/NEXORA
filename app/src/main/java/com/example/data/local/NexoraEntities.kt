package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "cached_conversations")
data class CachedConversationEntity(
    @PrimaryKey val id: String,
    val type: String, // direct | group | channel
    val title: String,
    val subtitle: String,
    val peerUserId: String? = null,
    val avatarUrl: String? = null,
    val unreadCount: Int = 0,
    val isOnline: Boolean = false,
    val isMuted: Boolean = false,
    val isEncrypted: Boolean = true,
    val disappearSeconds: Int? = null,
    val memberCount: Int = 2,
    val lastMessageTimeMs: Long = System.currentTimeMillis(),
    val lastSyncedAtMs: Long = 0L
)

@Entity(
    tableName = "cached_messages",
    indices = [
        Index(value = ["conversationId", "createdAtMs"]),
        Index(value = ["clientUuid"], unique = true),
        Index(value = ["deliveryStatus", "nextRetryAtMs"], name = "idx_cached_messages_status_retry")
    ]
)
data class CachedMessageEntity(
    @PrimaryKey val id: String,
    val clientUuid: String,
    val conversationId: String,
    val senderId: String,
    val senderName: String,
    val isOutgoing: Boolean,
    val messageType: String = "text", // text | image | video | audio | file | poll | location
    val plaintext: String,
    val replyToId: String? = null,
    val replyPreview: String? = null,
    val forwardedFromName: String? = null,
    val mediaLocalUri: String? = null,
    val mediaRemotePath: String? = null,
    val mediaFileName: String? = null,
    val mediaSizeBytes: Long = 0L,
    val mediaDurationSec: Int = 0,
    val deliveryStatus: String = "PENDING", // PENDING | SENDING | SENT | DELIVERED | READ | FAILED | SCHEDULED
    val reactionsSummary: String = "",
    val isPinned: Boolean = false,
    val isEdited: Boolean = false,
    val deletedForEveryone: Boolean = false,
    val deletedAtMs: Long? = null,
    val translatedText: String? = null,
    val expiresAtMs: Long? = null,
    val scheduledForMs: Long? = null,
    val retryCount: Int = 0,
    val nextRetryAtMs: Long = 0L,
    val lastError: String? = null,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = createdAtMs
)

@Entity(tableName = "media_transfers")
data class MediaTransferEntity(
    @PrimaryKey val id: String,
    val conversationId: String,
    val fileName: String,
    val mimeType: String,
    val localUri: String,
    val remotePath: String? = null,
    val totalBytes: Long,
    val transferredBytes: Long = 0L,
    val sha256Hash: String = "",
    val direction: String = "UPLOAD", // UPLOAD | DOWNLOAD
    val status: String = "QUEUED", // QUEUED | ACTIVE | PAUSED | COMPLETED | FAILED | CANCELLED
    val errorMessage: String? = null,
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "net_guard_logs")
data class NetGuardLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val phase: String, // BEFORE | AFTER | DIAGNOSTIC
    val networkType: String,
    val dnsProvider: String,
    val dnsLookupMs: Long,
    val tcpLatencyMs: Long,
    val throughputKbps: Long,
    val vpnActive: Boolean,
    val summary: String,
    val recordedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "nearby_transfers")
data class NearbyTransferEntity(
    @PrimaryKey val id: String,
    val peerName: String,
    val transport: String, // BLUETOOTH | WIFI_DIRECT | NEARBY_CONNECTIONS
    val payloadTitle: String,
    val sizeBytes: Long,
    val direction: String, // SENT | RECEIVED
    val encrypted: Boolean = true,
    val status: String = "COMPLETED",
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "call_history")
data class CallHistoryEntity(
    @PrimaryKey val id: String,
    val peerUserId: String,
    val peerName: String,
    val callType: String, // audio | video
    val direction: String, // outgoing | incoming
    val status: String, // completed | missed | rejected
    val durationSec: Int = 0,
    val stunReflexiveIp: String? = null,
    val startedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "verified_safety_numbers")
data class VerifiedSafetyNumberEntity(
    @PrimaryKey val peerUserId: String,
    val safetyNumber: String,
    val peerIdentityKeyB64: String,
    val isVerified: Boolean = false,
    val verifiedAtMs: Long = System.currentTimeMillis()
)
