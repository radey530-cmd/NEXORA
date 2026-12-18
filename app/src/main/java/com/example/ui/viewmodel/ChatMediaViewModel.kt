package com.example.ui.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.CachedConversationEntity
import com.example.data.local.CachedMessageEntity
import com.example.data.local.MediaTransferEntity
import com.example.data.local.MessageDao
import com.example.data.local.VerifiedSafetyNumberEntity
import com.example.data.model.ConversationFilter
import com.example.data.model.GroupSummaryDto
import com.example.data.remote.SupabaseRealtimeClient
import com.example.data.repository.ChatRepository
import com.example.data.repository.MediaRepository
import com.example.security.CryptoManager
import com.example.ui.theme.NexoraSoundEffects
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ChatMediaViewModel(
    private val chatRepository: ChatRepository,
    private val mediaRepository: MediaRepository,
    private val messageDao: MessageDao,
    private val cryptoManager: CryptoManager,
    realtimeClient: SupabaseRealtimeClient
) : ViewModel() {

    private val _filter = MutableStateFlow(ConversationFilter.ALL)
    val filter: StateFlow<ConversationFilter> = _filter.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    val realtimeConnected: StateFlow<Boolean> = realtimeClient.connected
    val groupsAndChannels: StateFlow<List<GroupSummaryDto>> = chatRepository.groupsAndChannels
    val typingUsers: StateFlow<Map<String, Boolean>> = chatRepository.typingUsers

    val filteredConversations: StateFlow<List<CachedConversationEntity>> = combine(
        chatRepository.conversationsFlow,
        _filter,
        _searchQuery
    ) { items, activeFilter, query ->
        items.filter { conv ->
            val matchesTab = when (activeFilter) {
                ConversationFilter.ALL -> true
                ConversationFilter.GROUPS -> conv.type == "group"
                ConversationFilter.CHANNELS -> conv.type == "channel"
            }
            val matchesQuery = query.isBlank() ||
                conv.title.contains(query, ignoreCase = true) ||
                conv.subtitle.contains(query, ignoreCase = true)
            matchesTab && matchesQuery
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val transfers: StateFlow<List<MediaTransferEntity>> = mediaRepository.transfersFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _activeSafetyNumber = MutableStateFlow<VerifiedSafetyNumberEntity?>(null)
    val activeSafetyNumber: StateFlow<VerifiedSafetyNumberEntity?> = _activeSafetyNumber.asStateFlow()

    private val _chatNotice = MutableStateFlow<String?>(null)
    val chatNotice: StateFlow<String?> = _chatNotice.asStateFlow()

    fun setFilter(filter: ConversationFilter) {
        _filter.value = filter
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun clearNotice() {
        _chatNotice.value = null
    }

    fun refreshConversations() {
        viewModelScope.launch {
            chatRepository.syncConversations()
            chatRepository.flushOutboxAndScheduled()
        }
    }

    fun openConversation(conversationId: String) {
        viewModelScope.launch {
            chatRepository.clearUnread(conversationId)
            chatRepository.syncMessagesForConversation(conversationId)
        }
    }

    fun loadOlderMessages(conversationId: String, beforeCreatedAtMs: Long, beforeId: String?) {
        viewModelScope.launch {
            chatRepository.loadOlderMessagesCursor(conversationId, beforeCreatedAtMs, beforeId)
        }
    }

    fun observeMessages(conversationId: String): Flow<List<CachedMessageEntity>> =
        chatRepository.observeMessages(conversationId)

    fun sendMessage(
        conversationId: String,
        text: String,
        replyToId: String? = null,
        replyPreview: String? = null,
        disappearSec: Int? = null,
        scheduledMs: Long? = null
    ) {
        if (text.isBlank()) return
        viewModelScope.launch {
            chatRepository.sendMessage(
                conversationId = conversationId,
                plaintext = text.trim(),
                replyToId = replyToId,
                replyPreview = replyPreview,
                disappearAfterSec = disappearSec,
                scheduledForMs = scheduledMs
            ).onSuccess {
                NexoraSoundEffects.playSend()
            }.onFailure {
                NexoraSoundEffects.playError()
                _chatNotice.value = it.message
            }
        }
    }

    fun sendPoll(conversationId: String, question: String, options: List<String>) {
        if (question.isBlank() || options.size < 2) return
        val formatted = "Poll: $question\n" + options.mapIndexed { idx, opt -> "${idx + 1}. $opt" }.joinToString("\n")
        viewModelScope.launch {
            chatRepository.sendMessage(conversationId, formatted, messageType = "poll")
                .onSuccess { NexoraSoundEffects.playSend() }
        }
    }

    fun editMessage(messageId: String, conversationId: String, newText: String) {
        viewModelScope.launch {
            chatRepository.editMessage(messageId, conversationId, newText)
        }
    }

    fun deleteMessage(messageId: String, forEveryone: Boolean) {
        viewModelScope.launch {
            chatRepository.deleteMessage(messageId, forEveryone)
        }
    }

    fun togglePin(messageId: String, pinned: Boolean) {
        viewModelScope.launch {
            chatRepository.togglePinMessage(messageId, pinned)
        }
    }

    fun react(messageId: String, current: String, emoji: String) {
        viewModelScope.launch {
            chatRepository.addReaction(messageId, current, emoji)
        }
    }

    fun notifyTyping(conversationId: String, isRecording: Boolean) {
        viewModelScope.launch {
            chatRepository.sendTyping(conversationId, isRecording)
        }
    }

    fun sendSelectedMedia(conversationId: String, uris: List<Uri>, messageType: String) {
        viewModelScope.launch {
            for (uri in uris) {
                mediaRepository.enqueueAndUploadUri(conversationId, uri, messageType)
                    .onSuccess { NexoraSoundEffects.playSend() }
                    .onFailure {
                        NexoraSoundEffects.playError()
                        _chatNotice.value = it.message
                    }
            }
        }
    }

    fun cancelTransfer(transferId: String) {
        viewModelScope.launch { mediaRepository.cancelTransfer(transferId) }
    }

    fun removeTransfer(transferId: String) {
        viewModelScope.launch { mediaRepository.removeTransferRecord(transferId) }
    }

    fun createGroupOrChannel(name: String, desc: String, isChannel: Boolean, isPublic: Boolean) {
        viewModelScope.launch {
            chatRepository.createGroupOrChannel(name, desc, isChannel, isPublic)
                .onSuccess { _chatNotice.value = if (isChannel) "Channel created" else "Group created" }
                .onFailure { _chatNotice.value = it.message }
        }
    }

    fun loadSafetyNumber(peerUserId: String) {
        viewModelScope.launch {
            chatRepository.computeOrGetSafetyNumber(peerUserId)
                .onSuccess { _activeSafetyNumber.value = it }
                .onFailure { _chatNotice.value = it.message }
        }
    }

    fun verifySafetyNumber(peerUserId: String) {
        viewModelScope.launch {
            chatRepository.markSafetyNumberVerified(peerUserId, true)
            _activeSafetyNumber.value = _activeSafetyNumber.value?.copy(isVerified = true)
            _chatNotice.value = "Safety number verified"
        }
    }

    suspend fun exportEncryptedBackup(passphrase: String): Result<ByteArray> = withContext(Dispatchers.IO) {
        runCatching {
            val rows = messageDao.getAllForBackup()
            val serialized = rows.joinToString("\n") {
                "${it.createdAtMs}|${it.conversationId}|${it.senderName}|${it.plaintext.replace("\n", " ")}"
            }
            cryptoManager.encryptLocalBackup(serialized, passphrase)
        }
    }

    class Factory(
        private val chatRepository: ChatRepository,
        private val mediaRepository: MediaRepository,
        private val messageDao: MessageDao,
        private val cryptoManager: CryptoManager,
        private val realtimeClient: SupabaseRealtimeClient
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ChatMediaViewModel(chatRepository, mediaRepository, messageDao, cryptoManager, realtimeClient) as T
        }
    }
}
