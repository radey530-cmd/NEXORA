package com.example.data.repository

import android.content.Context
import com.example.data.local.CachedConversationEntity
import com.example.data.local.CachedMessageEntity
import com.example.data.local.ConversationDao
import com.example.data.local.MessageDao
import com.example.data.local.SafetyNumberDao
import com.example.data.local.VerifiedSafetyNumberEntity
import com.example.data.model.ConversationDto
import com.example.data.model.E2eeKeyBundleDto
import com.example.data.model.GroupSummaryDto
import com.example.data.model.MessageDto
import com.example.data.model.UserProfile
import com.example.data.remote.RealtimeEvent
import com.example.data.remote.SupabaseRealtimeClient
import com.example.data.remote.SupabaseRestClient
import com.example.network.NetworkMonitor
import com.example.security.CryptoManager
import com.example.workers.SyncOutboxWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.builtins.ListSerializer
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.util.UUID
import kotlin.math.min

class ChatRepository(
    private val context: Context,
    private val conversationDao: ConversationDao,
    private val messageDao: MessageDao,
    private val safetyNumberDao: SafetyNumberDao,
    private val restClient: SupabaseRestClient,
    private val realtimeClient: SupabaseRealtimeClient,
    private val authRepository: AuthRepository,
    private val cryptoManager: CryptoManager,
    private val networkMonitor: NetworkMonitor
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sendMutex = Mutex()

    val conversationsFlow: Flow<List<CachedConversationEntity>> = conversationDao.observeAll()

    private val _groupsAndChannels = MutableStateFlow<List<GroupSummaryDto>>(emptyList())
    val groupsAndChannels: StateFlow<List<GroupSummaryDto>> = _groupsAndChannels.asStateFlow()

    private val _typingUsers = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    val typingUsers: StateFlow<Map<String, Boolean>> = _typingUsers.asStateFlow()

    private val keyCache = mutableMapOf<String, ByteArray>()

    init {
        scope.launch {
            realtimeClient.events.collect { event ->
                when (event) {
                    is RealtimeEvent.PostgresInsert -> handleRealtimeMessageRecord(event.table, event.record)
                    is RealtimeEvent.PostgresUpdate -> handleRealtimeMessageRecord(event.table, event.record)
                    is RealtimeEvent.TypingIndicator -> {
                        if (event.userId != authRepository.session.value?.userId) {
                            _typingUsers.value = _typingUsers.value + (event.conversationId to event.isRecording)
                        }
                    }
                    is RealtimeEvent.Reconnected -> {
                        flushOutboxAndScheduled(forceIgnoreBackoff = true)
                        recoverMissedMessagesForSyncedConversations()
                    }
                    is RealtimeEvent.IceCandidate -> Unit
                }
            }
        }

        // Automatic offline -> online reconnection & Smart Sync
        scope.launch {
            var wasOnline = networkMonitor.isOnline.value
            networkMonitor.isOnline.collect { online ->
                if (online && !wasOnline) {
                    realtimeClient.reconnectIfNeeded()
                    flushOutboxAndScheduled(forceIgnoreBackoff = true)
                    recoverMissedMessagesForSyncedConversations()
                }
                wasOnline = online
            }
        }
    }

    fun observeMessages(conversationId: String): Flow<List<CachedMessageEntity>> =
        messageDao.observeConversationMessages(conversationId)

    suspend fun clearUnread(conversationId: String) = conversationDao.clearUnread(conversationId)

    suspend fun toggleMuteConversation(conversationId: String, muted: Boolean) {
        conversationDao.setMuted(conversationId, muted)
        val auth = authRepository.session.value ?: return
        restClient.patch(
            "conversation_members?conversation_id=eq.$conversationId&user_id=eq.${auth.userId}",
            JSONObject().put("is_muted", muted).toString(),
            auth.accessToken
        )
    }

    suspend fun syncConversations(): Result<Unit> {
        val auth = authRepository.session.value ?: return Result.failure(IllegalStateException("Not signed in"))
        val token = auth.accessToken

        return restClient.get("conversations?order=updated_at.desc", token).map { raw ->
            val list = restClient.json.decodeFromString(ListSerializer(ConversationDto.serializer()), raw)
            val entities = list.map { conv ->
                val existing = conversationDao.getById(conv.id)
                var title = conv.title ?: existing?.title ?: "NEXORA Chat"
                var peerId = existing?.peerUserId
                var isOnline = existing?.isOnline ?: false

                if (conv.type == "direct") {
                    restClient.get("conversation_members?conversation_id=eq.${conv.id}&user_id=neq.${auth.userId}&select=user_id", token)
                        .onSuccess { memRaw ->
                            val arr = JSONArray(memRaw)
                            if (arr.length() > 0) {
                                peerId = arr.getJSONObject(0).getString("user_id")
                                restClient.get("profiles?id=eq.$peerId&select=*", token).onSuccess { pRaw ->
                                    val prof = restClient.json.decodeFromString(ListSerializer(UserProfile.serializer()), pRaw).firstOrNull()
                                    if (prof != null) {
                                        title = prof.fullName
                                        isOnline = prof.isOnline
                                    }
                                }
                            }
                        }
                }

                // Subscribe only to authorized conversations where membership exists
                realtimeClient.joinConversationBroadcast(conv.id, token)

                CachedConversationEntity(
                    id = conv.id,
                    type = conv.type,
                    title = title,
                    subtitle = existing?.subtitle ?: if (conv.isEncrypted) "E2EE Active" else "Channel",
                    peerUserId = peerId,
                    avatarUrl = conv.avatarUrl,
                    unreadCount = existing?.unreadCount ?: 0,
                    isOnline = isOnline,
                    isMuted = existing?.isMuted ?: false,
                    isEncrypted = conv.isEncrypted,
                    disappearSeconds = conv.disappearSeconds,
                    lastMessageTimeMs = parseEpochMs(conv.updatedAt),
                    lastSyncedAtMs = existing?.lastSyncedAtMs ?: 0L
                )
            }
            conversationDao.upsertAll(entities)
            syncGroupsAndChannels()
        }
    }

    /**
     * Cursor-based initial / missed-message sync into Room as single source of truth.
     */
    suspend fun syncMessagesForConversation(conversationId: String): Result<Unit> {
        val auth = authRepository.session.value ?: return Result.failure(IllegalStateException("Not signed in"))
        realtimeClient.joinConversationBroadcast(conversationId, auth.accessToken)
        val convKey = resolveConversationKey(conversationId)
        val existingConv = conversationDao.getById(conversationId)
        val sinceMs = existingConv?.lastSyncedAtMs ?: 0L

        val res = if (sinceMs > 0L) {
            val rpcBody = JSONObject().apply {
                put("p_conversation_id", conversationId)
                put("p_since", Instant.ofEpochMilli((sinceMs - 2_000L).coerceAtLeast(0L)).toString())
                put("p_limit", 200)
            }.toString()
            restClient.rpc("sync_messages_since", rpcBody, auth.accessToken)
                .recoverCatching {
                    restClient.get("messages?conversation_id=eq.$conversationId&order=created_at.desc&limit=50", auth.accessToken).getOrThrow()
                }
        } else {
            val rpcBody = JSONObject().apply {
                put("p_conversation_id", conversationId)
                put("p_limit", 50)
            }.toString()
            restClient.rpc("get_messages_cursor", rpcBody, auth.accessToken)
                .recoverCatching {
                    restClient.get("messages?conversation_id=eq.$conversationId&order=created_at.desc&limit=50", auth.accessToken).getOrThrow()
                }
        }

        return res.map { raw ->
            val dtos = restClient.json.decodeFromString(ListSerializer(MessageDto.serializer()), raw)
            val entities = dtos.map { dto -> dtoToEntity(dto, auth.userId, convKey, incomingDefaultStatus = "READ") }
            messageDao.mergeRemoteIdempotent(entities)
            val maxUpdated = dtos.maxOfOrNull { parseEpochMs(it.updatedAt.ifBlank { it.createdAt }) } ?: System.currentTimeMillis()
            conversationDao.updateSyncCheckpoint(conversationId, maxUpdated)
            markConversationRead(conversationId, entities)
        }
    }

    /**
     * Loads an older page before the oldest currently cached message using keyset cursor pagination.
     */
    suspend fun loadOlderMessagesCursor(conversationId: String, beforeCreatedAtMs: Long, beforeId: String?, limit: Int = 40): Result<Int> {
        val auth = authRepository.session.value ?: return Result.failure(IllegalStateException("Not signed in"))
        val convKey = resolveConversationKey(conversationId)
        val rpcBody = JSONObject().apply {
            put("p_conversation_id", conversationId)
            put("p_before_created_at", Instant.ofEpochMilli(beforeCreatedAtMs).toString())
            if (beforeId != null) put("p_before_id", beforeId)
            put("p_limit", limit)
        }.toString()

        return restClient.rpc("get_messages_cursor", rpcBody, auth.accessToken)
            .recoverCatching {
                val iso = Instant.ofEpochMilli(beforeCreatedAtMs).toString()
                restClient.get(
                    "messages?conversation_id=eq.$conversationId&created_at=lt.$iso&order=created_at.desc&limit=$limit",
                    auth.accessToken
                ).getOrThrow()
            }
            .map { raw ->
                val dtos = restClient.json.decodeFromString(ListSerializer(MessageDto.serializer()), raw)
                val entities = dtos.map { dto -> dtoToEntity(dto, auth.userId, convKey, incomingDefaultStatus = "READ") }
                messageDao.mergeRemoteIdempotent(entities)
                entities.size
            }
    }

    suspend fun recoverMissedMessagesForSyncedConversations() {
        if (authRepository.session.value == null) return
        val ids = conversationDao.getAllIds()
        for (convId in ids) {
            runCatching { syncMessagesForConversation(convId) }
        }
    }

    suspend fun sendMessage(
        conversationId: String,
        plaintext: String,
        messageType: String = "text",
        replyToId: String? = null,
        replyPreview: String? = null,
        disappearAfterSec: Int? = null,
        scheduledForMs: Long? = null
    ): Result<CachedMessageEntity> {
        val auth = authRepository.session.value ?: return Result.failure(IllegalStateException("Sign in required to send cloud messages"))
        val clientUuid = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val isScheduled = scheduledForMs != null && scheduledForMs > now

        val entity = CachedMessageEntity(
            id = clientUuid,
            clientUuid = clientUuid,
            conversationId = conversationId,
            senderId = auth.userId,
            senderName = authRepository.profile.value?.fullName ?: "Me",
            isOutgoing = true,
            messageType = messageType,
            plaintext = plaintext,
            replyToId = replyToId,
            replyPreview = replyPreview,
            deliveryStatus = if (isScheduled) "SCHEDULED" else "PENDING",
            expiresAtMs = disappearAfterSec?.let { now + it * 1000L },
            scheduledForMs = scheduledForMs,
            createdAtMs = now,
            updatedAtMs = now
        )
        messageDao.upsert(entity)
        conversationDao.getById(conversationId)?.let { conv ->
            conversationDao.upsert(conv.copy(subtitle = plaintext.take(60), lastMessageTimeMs = now))
        }

        if (isScheduled) return Result.success(entity)
        return pushMessageToServer(entity)
    }

    suspend fun pushMessageToServer(entity: CachedMessageEntity): Result<CachedMessageEntity> = sendMutex.withLock {
        val auth = authRepository.session.value ?: return Result.failure(IllegalStateException("Not signed in"))
        val now = System.currentTimeMillis()

        // Atomic claim transitions PENDING/FAILED -> SENDING so retries cannot double-send concurrently
        val claimed = messageDao.claimForSending(entity.clientUuid, now)
        if (claimed == 0) {
            val latest = messageDao.getByClientUuid(entity.clientUuid)
            if (latest != null && latest.deliveryStatus in setOf("SENT", "DELIVERED", "READ")) {
                return Result.success(latest)
            }
        }

        if (!networkMonitor.isOnline.value) {
            scheduleFailureBackoff(entity, "Device offline — queued for automatic sync")
            return Result.failure(IllegalStateException("Device offline — queued in outbox"))
        }

        val convKey = resolveConversationKey(entity.conversationId)
        val ciphertext = cryptoManager.encryptMessage(entity.plaintext, convKey, entity.clientUuid)

        val rpcBody = JSONObject().apply {
            put("p_conversation_id", entity.conversationId)
            put("p_client_uuid", entity.clientUuid)
            put("p_message_type", entity.messageType)
            put("p_ciphertext", ciphertext)
            if (entity.replyToId != null) put("p_reply_to_message_id", entity.replyToId)
            if (entity.expiresAtMs != null) put("p_expires_at", Instant.ofEpochMilli(entity.expiresAtMs).toString())
        }.toString()

        val result = restClient.rpc("send_message_idempotent", rpcBody, auth.accessToken)
            .recoverCatching {
                val payload = JSONObject().apply {
                    put("client_uuid", entity.clientUuid)
                    put("conversation_id", entity.conversationId)
                    put("sender_id", auth.userId)
                    put("message_type", entity.messageType)
                    put("ciphertext", ciphertext)
                    if (entity.replyToId != null) put("reply_to_message_id", entity.replyToId)
                    if (entity.expiresAtMs != null) put("expires_at", Instant.ofEpochMilli(entity.expiresAtMs).toString())
                }.toString()
                restClient.post(
                    "messages?on_conflict=sender_id,client_uuid",
                    payload,
                    auth.accessToken,
                    prefer = "resolution=merge-duplicates,return=representation"
                ).getOrThrow()
            }

        return result.map { raw ->
            val saved = restClient.json.decodeFromString(ListSerializer(MessageDto.serializer()), raw).firstOrNull()
            val syncedId = saved?.id ?: entity.id
            val updatedMs = saved?.updatedAt?.takeIf { it.isNotBlank() }?.let { parseEpochMs(it) } ?: System.currentTimeMillis()
            val synced = entity.copy(
                id = syncedId,
                deliveryStatus = "SENT",
                retryCount = 0,
                nextRetryAtMs = 0L,
                lastError = null,
                updatedAtMs = updatedMs
            )
            messageDao.mergeRemoteIdempotent(listOf(synced))
            synced
        }.onFailure { err ->
            scheduleFailureBackoff(entity, err.message)
        }
    }

    private suspend fun scheduleFailureBackoff(entity: CachedMessageEntity, error: String?) {
        val now = System.currentTimeMillis()
        val nextRetry = entity.retryCount + 1
        val delayMs = min(300_000L, 1_000L shl min(nextRetry, 8))
        messageDao.markFailedWithBackoff(
            clientUuid = entity.clientUuid,
            retryCount = nextRetry,
            nextRetryAtMs = now + delayMs,
            error = error,
            nowMs = now
        )
        SyncOutboxWorker.enqueueImmediateBackoffSync(context)
    }

    suspend fun flushOutboxAndScheduled(forceIgnoreBackoff: Boolean = false): Int {
        val now = System.currentTimeMillis()
        messageDao.getDueScheduledMessages(now).forEach { msg ->
            messageDao.upsert(msg.copy(deliveryStatus = "PENDING", nextRetryAtMs = 0L, updatedAtMs = now))
        }
        val queue = if (forceIgnoreBackoff) {
            messageDao.getPendingOutbox()
        } else {
            messageDao.getReadyOutbox(now)
        }
        var synced = 0
        for (msg in queue) {
            if (pushMessageToServer(msg).isSuccess) synced++
        }
        messageDao.getExpiredMessages(now).forEach { expired ->
            messageDao.deleteLocal(expired.id)
        }
        return synced
    }

    suspend fun editMessage(messageId: String, conversationId: String, newPlaintext: String): Result<Unit> {
        val auth = authRepository.session.value ?: return Result.failure(IllegalStateException("Not signed in"))
        val existing = messageDao.getById(messageId)
        val now = System.currentTimeMillis()
        messageDao.updateEditedText(messageId, newPlaintext, now)
        val convKey = resolveConversationKey(conversationId)
        val ciphertext = cryptoManager.encryptMessage(newPlaintext, convKey, existing?.clientUuid ?: messageId)
        val body = JSONObject().apply {
            put("ciphertext", ciphertext)
            put("is_edited", true)
        }.toString()
        return restClient.patch("messages?id=eq.$messageId&sender_id=eq.${auth.userId}", body, auth.accessToken).map { }
    }

    suspend fun deleteMessage(messageId: String, forEveryone: Boolean): Result<Unit> {
        if (!forEveryone) {
            messageDao.deleteLocal(messageId)
            return Result.success(Unit)
        }
        val auth = authRepository.session.value ?: return Result.failure(IllegalStateException("Not signed in"))
        messageDao.markDeletedForEveryone(messageId)
        val body = JSONObject().apply {
            put("deleted_for_everyone", true)
            put("ciphertext", "")
        }.toString()
        return restClient.patch("messages?id=eq.$messageId&sender_id=eq.${auth.userId}", body, auth.accessToken).map { }
    }

    suspend fun togglePinMessage(messageId: String, pinned: Boolean) {
        messageDao.setPinned(messageId, pinned)
        val auth = authRepository.session.value ?: return
        restClient.patch("messages?id=eq.$messageId", JSONObject().put("is_pinned", pinned).toString(), auth.accessToken)
    }

    suspend fun addReaction(messageId: String, currentReactions: String, emoji: String) {
        val next = if (currentReactions.contains(emoji)) currentReactions else "$currentReactions $emoji".trim()
        messageDao.setReactions(messageId, next)
    }

    suspend fun sendTyping(conversationId: String, isRecording: Boolean) {
        val uid = authRepository.session.value?.userId ?: return
        realtimeClient.sendTyping(conversationId, uid, isRecording)
    }

    suspend fun searchLocal(conversationId: String?, query: String): List<CachedMessageEntity> {
        if (query.isBlank()) return emptyList()
        return if (conversationId != null) {
            messageDao.searchInConversation(conversationId, query)
        } else {
            messageDao.semanticLocalSearch(query)
        }
    }

    suspend fun createGroupOrChannel(name: String, description: String, isChannel: Boolean, isPublic: Boolean): Result<String> {
        val auth = authRepository.session.value ?: return Result.failure(IllegalStateException("Sign in required"))
        val token = auth.accessToken
        val rpcBody = JSONObject().apply {
            put("p_name", name.trim())
            put("p_description", description.trim())
            put("p_is_channel", isChannel)
            put("p_is_public", isPublic)
        }.toString()

        return restClient.rpc("create_group_or_channel_tx", rpcBody, token).mapCatching { raw ->
            val convId = raw.trim().removeSurrounding("\"")
            syncConversations()
            convId
        }
    }

    suspend fun syncGroupsAndChannels() {
        val auth = authRepository.session.value ?: return
        val items = mutableListOf<GroupSummaryDto>()
        restClient.get("groups?select=*", auth.accessToken).onSuccess { raw ->
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                items += GroupSummaryDto(
                    id = obj.getString("id"),
                    name = obj.getString("name"),
                    description = obj.optString("description"),
                    inviteToken = obj.optString("invite_token"),
                    onlyAdminsCanPost = obj.optBoolean("only_admins_can_post", false),
                    isChannel = false
                )
            }
        }
        restClient.get("channels?select=*", auth.accessToken).onSuccess { raw ->
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                items += GroupSummaryDto(
                    id = obj.getString("id"),
                    name = obj.getString("name"),
                    description = obj.optString("description"),
                    inviteToken = obj.optString("invite_token"),
                    isChannel = true,
                    isPublic = obj.optBoolean("is_public", false)
                )
            }
        }
        _groupsAndChannels.value = items
    }

    suspend fun computeOrGetSafetyNumber(peerUserId: String): Result<VerifiedSafetyNumberEntity> {
        val auth = authRepository.session.value ?: return Result.failure(IllegalStateException("Not signed in"))
        val existing = safetyNumberDao.getForPeer(peerUserId)
        val raw = restClient.get("e2ee_key_bundles?user_id=eq.$peerUserId&select=*", auth.accessToken).getOrElse {
            return if (existing != null) Result.success(existing) else Result.failure(it)
        }
        val bundle = restClient.json.decodeFromString(ListSerializer(E2eeKeyBundleDto.serializer()), raw).firstOrNull()
            ?: return Result.failure(IllegalStateException("Peer has not published E2EE keys yet"))

        val local = cryptoManager.getOrCreateIdentityKeys()
        val peerPubBytes = android.util.Base64.decode(bundle.identityPublicKey, android.util.Base64.NO_WRAP)
        val number = cryptoManager.computeSafetyNumber(auth.userId, local.identityPublic, peerUserId, peerPubBytes)
        val entry = VerifiedSafetyNumberEntity(
            peerUserId = peerUserId,
            safetyNumber = number,
            peerIdentityKeyB64 = bundle.identityPublicKey,
            isVerified = existing?.isVerified == true && existing.peerIdentityKeyB64 == bundle.identityPublicKey
        )
        safetyNumberDao.upsert(entry)
        return Result.success(entry)
    }

    suspend fun markSafetyNumberVerified(peerUserId: String, verified: Boolean) {
        val existing = safetyNumberDao.getForPeer(peerUserId) ?: return
        safetyNumberDao.upsert(existing.copy(isVerified = verified, verifiedAtMs = System.currentTimeMillis()))
    }

    suspend fun resolveConversationKey(conversationId: String): ByteArray {
        keyCache[conversationId]?.let { return it }
        val conv = conversationDao.getById(conversationId)
        val auth = authRepository.session.value
        val peerPubB64 = if (conv?.peerUserId != null && auth != null) {
            restClient.get("e2ee_key_bundles?user_id=eq.${conv.peerUserId}&select=identity_public_key", auth.accessToken)
                .getOrNull()?.let { raw ->
                    val arr = JSONArray(raw)
                    if (arr.length() > 0) arr.getJSONObject(0).optString("identity_public_key") else null
                }
        } else null
        return cryptoManager.deriveConversationKey(peerPubB64).also { keyCache[conversationId] = it }
    }

    private suspend fun markConversationRead(conversationId: String, messages: List<CachedMessageEntity>) {
        val auth = authRepository.session.value ?: return
        val incoming = messages.filter { !it.isOutgoing && it.id != it.clientUuid }
        for (msg in incoming.takeLast(15)) {
            upsertReceipt(msg.id, auth.userId, "read", auth.accessToken)
        }
        conversationDao.clearUnread(conversationId)
    }

    private suspend fun upsertReceipt(messageId: String, userId: String, status: String, token: String) {
        val body = JSONObject().apply {
            put("message_id", messageId)
            put("user_id", userId)
            put("status", status)
        }.toString()
        restClient.post("message_receipts?on_conflict=message_id,user_id", body, token, prefer = "resolution=merge-duplicates")
    }

    private suspend fun handleRealtimeMessageRecord(table: String, record: JSONObject) {
        if (table == "messages") {
            val convId = record.optString("conversation_id")
            val msgId = record.optString("id")
            val clientUuid = record.optString("client_uuid")
            val senderId = record.optString("sender_id")
            val auth = authRepository.session.value ?: return
            val convKey = resolveConversationKey(convId)
            val deleted = record.optBoolean("deleted_for_everyone", false)
            val plaintext = if (deleted) "" else cryptoManager.decryptMessage(record.optString("ciphertext"), convKey, clientUuid)
            val createdMs = parseEpochMs(record.optString("created_at"))
            val updatedMs = parseEpochMs(record.optString("updated_at", record.optString("created_at")))
            val entity = CachedMessageEntity(
                id = msgId,
                clientUuid = clientUuid,
                conversationId = convId,
                senderId = senderId,
                senderName = if (senderId == auth.userId) "Me" else "Peer",
                isOutgoing = senderId == auth.userId,
                messageType = record.optString("message_type", "text"),
                plaintext = plaintext,
                isPinned = record.optBoolean("is_pinned", false),
                isEdited = record.optBoolean("is_edited", false),
                deletedForEveryone = deleted,
                deletedAtMs = record.optString("deleted_at").takeIf { it.isNotBlank() && it != "null" }?.let { parseEpochMs(it) },
                deliveryStatus = if (senderId == auth.userId) "SENT" else "DELIVERED",
                createdAtMs = createdMs,
                updatedAtMs = updatedMs
            )
            messageDao.mergeRemoteIdempotent(listOf(entity))
            conversationDao.updateSyncCheckpoint(convId, updatedMs)

            if (senderId != auth.userId && msgId.isNotBlank()) {
                upsertReceipt(msgId, auth.userId, "delivered", auth.accessToken)
            }
        } else if (table == "message_receipts") {
            val msgId = record.optString("message_id")
            val status = record.optString("status").uppercase()
            if (msgId.isNotBlank() && status in setOf("SENT", "DELIVERED", "READ")) {
                messageDao.advanceDeliveryStatus(msgId, status)
            }
        }
    }

    private fun dtoToEntity(dto: MessageDto, myUid: String, convKey: ByteArray, incomingDefaultStatus: String): CachedMessageEntity {
        val decrypted = if (dto.deletedForEveryone) "" else cryptoManager.decryptMessage(dto.ciphertext, convKey, dto.clientUuid)
        val createdMs = parseEpochMs(dto.createdAt)
        val updatedMs = parseEpochMs(dto.updatedAt.ifBlank { dto.createdAt })
        return CachedMessageEntity(
            id = dto.id,
            clientUuid = dto.clientUuid,
            conversationId = dto.conversationId,
            senderId = dto.senderId,
            senderName = if (dto.senderId == myUid) "Me" else "Peer",
            isOutgoing = dto.senderId == myUid,
            messageType = dto.messageType,
            plaintext = decrypted,
            replyToId = dto.replyToMessageId,
            isPinned = dto.isPinned,
            isEdited = dto.isEdited,
            deletedForEveryone = dto.deletedForEveryone,
            deletedAtMs = dto.deletedAt?.let { parseEpochMs(it) },
            deliveryStatus = if (dto.senderId == myUid) "SENT" else incomingDefaultStatus,
            expiresAtMs = dto.expiresAt?.let { parseEpochMs(it) },
            createdAtMs = createdMs,
            updatedAtMs = updatedMs
        )
    }

    private fun parseEpochMs(iso: String?): Long {
        if (iso.isNullOrBlank()) return System.currentTimeMillis()
        return runCatching { Instant.parse(iso).toEpochMilli() }.getOrDefault(System.currentTimeMillis())
    }
}
