package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface ConversationDao {
    @Query("SELECT * FROM cached_conversations ORDER BY lastMessageTimeMs DESC")
    fun observeAll(): Flow<List<CachedConversationEntity>>

    @Query("SELECT * FROM cached_conversations WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): CachedConversationEntity?

    @Query("SELECT id FROM cached_conversations")
    suspend fun getAllIds(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<CachedConversationEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: CachedConversationEntity)

    @Query("UPDATE cached_conversations SET unreadCount = 0 WHERE id = :id")
    suspend fun clearUnread(id: String)

    @Query("UPDATE cached_conversations SET isMuted = :muted WHERE id = :id")
    suspend fun setMuted(id: String, muted: Boolean)

    @Query("UPDATE cached_conversations SET lastSyncedAtMs = :syncedAtMs WHERE id = :id")
    suspend fun updateSyncCheckpoint(id: String, syncedAtMs: Long)
}

@Dao
interface MessageDao {
    @Query("SELECT * FROM cached_messages WHERE conversationId = :conversationId ORDER BY createdAtMs ASC, id ASC")
    fun observeConversationMessages(conversationId: String): Flow<List<CachedMessageEntity>>

    @Query("SELECT * FROM cached_messages WHERE conversationId = :conversationId AND createdAtMs < :beforeCreatedAtMs ORDER BY createdAtMs DESC, id DESC LIMIT :limit")
    suspend fun getMessagesBefore(conversationId: String, beforeCreatedAtMs: Long, limit: Int): List<CachedMessageEntity>

    @Query("SELECT * FROM cached_messages WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): CachedMessageEntity?

    @Query("SELECT * FROM cached_messages WHERE conversationId = :conversationId AND plaintext LIKE '%' || :query || '%' ORDER BY createdAtMs DESC")
    suspend fun searchInConversation(conversationId: String, query: String): List<CachedMessageEntity>

    @Query("SELECT * FROM cached_messages WHERE plaintext LIKE '%' || :query || '%' ORDER BY createdAtMs DESC LIMIT 50")
    suspend fun semanticLocalSearch(query: String): List<CachedMessageEntity>

    @Query("SELECT * FROM cached_messages WHERE deliveryStatus IN ('PENDING', 'FAILED') ORDER BY createdAtMs ASC")
    suspend fun getPendingOutbox(): List<CachedMessageEntity>

    @Query("SELECT * FROM cached_messages WHERE deliveryStatus IN ('PENDING', 'FAILED') AND nextRetryAtMs <= :nowMs ORDER BY createdAtMs ASC")
    suspend fun getReadyOutbox(nowMs: Long): List<CachedMessageEntity>

    @Query("UPDATE cached_messages SET deliveryStatus = 'SENDING', updatedAtMs = :nowMs WHERE clientUuid = :clientUuid AND deliveryStatus IN ('PENDING', 'FAILED')")
    suspend fun claimForSending(clientUuid: String, nowMs: Long): Int

    @Query("UPDATE cached_messages SET id = :serverId, deliveryStatus = 'SENT', retryCount = 0, nextRetryAtMs = 0, lastError = NULL, updatedAtMs = :updatedAtMs WHERE clientUuid = :clientUuid")
    suspend fun markSentWithServerId(clientUuid: String, serverId: String, updatedAtMs: Long)

    @Query("UPDATE cached_messages SET deliveryStatus = 'FAILED', retryCount = :retryCount, nextRetryAtMs = :nextRetryAtMs, lastError = :error, updatedAtMs = :nowMs WHERE clientUuid = :clientUuid")
    suspend fun markFailedWithBackoff(clientUuid: String, retryCount: Int, nextRetryAtMs: Long, error: String?, nowMs: Long)

    @Query("SELECT * FROM cached_messages WHERE deliveryStatus = 'SCHEDULED' AND scheduledForMs <= :nowMs")
    suspend fun getDueScheduledMessages(nowMs: Long): List<CachedMessageEntity>

    @Query("SELECT * FROM cached_messages WHERE expiresAtMs IS NOT NULL AND expiresAtMs <= :nowMs")
    suspend fun getExpiredMessages(nowMs: Long): List<CachedMessageEntity>

    @Query("SELECT * FROM cached_messages WHERE clientUuid = :clientUuid LIMIT 1")
    suspend fun getByClientUuid(clientUuid: String): CachedMessageEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(message: CachedMessageEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(messages: List<CachedMessageEntity>)

    /**
     * Conflict-safe idempotent merge: reconciles clientUuid & server id, rejects stale writes,
     * and enforces monotonic delivery status progression (PENDING < SENDING < SENT < DELIVERED < READ).
     */
    @Transaction
    suspend fun mergeRemoteIdempotent(incoming: List<CachedMessageEntity>) {
        for (remote in incoming) {
            val byClient = getByClientUuid(remote.clientUuid)
            val existing = byClient ?: getById(remote.id)
            if (existing == null) {
                upsert(remote)
                continue
            }
            if (existing.id != remote.id) {
                // Rekey optimistic local row (id == clientUuid) to canonical server UUID cleanly
                deleteLocal(existing.id)
            }
            val mergedStatus = maxStatus(existing.deliveryStatus, remote.deliveryStatus)
            val keepLocalContent = existing.updatedAtMs > remote.updatedAtMs && !remote.deletedForEveryone
            upsert(
                if (keepLocalContent) {
                    existing.copy(id = remote.id, deliveryStatus = mergedStatus)
                } else {
                    remote.copy(
                        replyPreview = remote.replyPreview ?: existing.replyPreview,
                        mediaLocalUri = remote.mediaLocalUri ?: existing.mediaLocalUri,
                        translatedText = remote.translatedText ?: existing.translatedText,
                        deliveryStatus = mergedStatus
                    )
                }
            )
        }
    }

    @Query(
        """
        UPDATE cached_messages
        SET deliveryStatus = :newStatus, updatedAtMs = :nowMs
        WHERE (id = :idOrClientUuid OR clientUuid = :idOrClientUuid)
          AND (
            CASE deliveryStatus
                WHEN 'FAILED' THEN 0
                WHEN 'PENDING' THEN 1
                WHEN 'SENDING' THEN 2
                WHEN 'SENT' THEN 3
                WHEN 'DELIVERED' THEN 4
                WHEN 'READ' THEN 5
                ELSE 0
            END
          ) < (
            CASE :newStatus
                WHEN 'FAILED' THEN 0
                WHEN 'PENDING' THEN 1
                WHEN 'SENDING' THEN 2
                WHEN 'SENT' THEN 3
                WHEN 'DELIVERED' THEN 4
                WHEN 'READ' THEN 5
                ELSE 0
            END
          )
        """
    )
    suspend fun advanceDeliveryStatus(idOrClientUuid: String, newStatus: String, nowMs: Long = System.currentTimeMillis())

    @Query("UPDATE cached_messages SET deliveryStatus = :status WHERE clientUuid = :clientUuid")
    suspend fun updateStatusByClientUuid(clientUuid: String, status: String)

    @Query("UPDATE cached_messages SET plaintext = :newText, isEdited = 1, updatedAtMs = :nowMs WHERE id = :messageId")
    suspend fun updateEditedText(messageId: String, newText: String, nowMs: Long = System.currentTimeMillis())

    @Query("UPDATE cached_messages SET deletedForEveryone = 1, plaintext = '', deletedAtMs = :nowMs, updatedAtMs = :nowMs WHERE id = :messageId")
    suspend fun markDeletedForEveryone(messageId: String, nowMs: Long = System.currentTimeMillis())

    @Query("DELETE FROM cached_messages WHERE id = :messageId")
    suspend fun deleteLocal(messageId: String)

    @Query("UPDATE cached_messages SET isPinned = :pinned, updatedAtMs = :nowMs WHERE id = :messageId")
    suspend fun setPinned(messageId: String, pinned: Boolean, nowMs: Long = System.currentTimeMillis())

    @Query("UPDATE cached_messages SET reactionsSummary = :reactions, updatedAtMs = :nowMs WHERE id = :messageId")
    suspend fun setReactions(messageId: String, reactions: String, nowMs: Long = System.currentTimeMillis())

    @Query("UPDATE cached_messages SET translatedText = :translated WHERE id = :messageId")
    suspend fun setTranslation(messageId: String, translated: String)

    @Query("SELECT * FROM cached_messages ORDER BY createdAtMs DESC LIMIT 500")
    suspend fun getAllForBackup(): List<CachedMessageEntity>

    companion object {
        private fun rank(status: String): Int = when (status) {
            "FAILED" -> 0
            "PENDING" -> 1
            "SENDING" -> 2
            "SENT" -> 3
            "DELIVERED" -> 4
            "READ" -> 5
            else -> 0
        }

        fun maxStatus(a: String, b: String): String = if (rank(a) >= rank(b)) a else b
    }
}

@Dao
interface MediaTransferDao {
    @Query("SELECT * FROM media_transfers ORDER BY updatedAtMs DESC")
    fun observeAll(): Flow<List<MediaTransferEntity>>

    @Query("SELECT * FROM media_transfers WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): MediaTransferEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: MediaTransferEntity)

    @Query("UPDATE media_transfers SET transferredBytes = :bytes, status = :status, updatedAtMs = :now WHERE id = :id")
    suspend fun updateProgress(id: String, bytes: Long, status: String, now: Long = System.currentTimeMillis())

    @Query("DELETE FROM media_transfers WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface NetGuardDao {
    @Query("SELECT * FROM net_guard_logs ORDER BY recordedAtMs DESC LIMIT 40")
    fun observeLogs(): Flow<List<NetGuardLogEntity>>

    @Insert
    suspend fun insertLog(log: NetGuardLogEntity)
}

@Dao
interface NearbyDao {
    @Query("SELECT * FROM nearby_transfers ORDER BY createdAtMs DESC LIMIT 40")
    fun observeTransfers(): Flow<List<NearbyTransferEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(transfer: NearbyTransferEntity)
}

@Dao
interface CallHistoryDao {
    @Query("SELECT * FROM call_history ORDER BY startedAtMs DESC LIMIT 50")
    fun observeAll(): Flow<List<CallHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(call: CallHistoryEntity)
}

@Dao
interface SafetyNumberDao {
    @Query("SELECT * FROM verified_safety_numbers WHERE peerUserId = :peerId LIMIT 1")
    suspend fun getForPeer(peerId: String): VerifiedSafetyNumberEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: VerifiedSafetyNumberEntity)
}
