package com.example.data.repository

import com.example.data.model.FriendRequestDto
import com.example.data.model.UserProfile
import com.example.data.remote.SupabaseRestClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.builtins.ListSerializer
import org.json.JSONArray
import org.json.JSONObject

class FriendsRepository(
    private val restClient: SupabaseRestClient,
    private val authRepository: AuthRepository
) {
    private val _friends = MutableStateFlow<List<UserProfile>>(emptyList())
    val friends: StateFlow<List<UserProfile>> = _friends.asStateFlow()

    private val _incomingRequests = MutableStateFlow<List<FriendRequestDto>>(emptyList())
    val incomingRequests: StateFlow<List<FriendRequestDto>> = _incomingRequests.asStateFlow()

    private val _outgoingRequests = MutableStateFlow<List<FriendRequestDto>>(emptyList())
    val outgoingRequests: StateFlow<List<FriendRequestDto>> = _outgoingRequests.asStateFlow()

    private val _searchedProfile = MutableStateFlow<UserProfile?>(null)
    val searchedProfile: StateFlow<UserProfile?> = _searchedProfile.asStateFlow()

    suspend fun lookupByInviteCode(code: String): Result<UserProfile> {
        val token = authRepository.session.value?.accessToken
            ?: return Result.failure(IllegalStateException("Sign in required to search invite codes"))
        val clean = code.trim().uppercase()
        if (!clean.matches(Regex("^NX-[A-Z0-9]{4}-[A-Z0-9]{4}$"))) {
            return Result.failure(IllegalArgumentException("Invalid invite code format (expected NX-XXXX-XXXX)"))
        }
        return restClient.get("invite_codes?code=eq.$clean&is_active=eq.true&select=user_id", token)
            .mapCatching { raw ->
                val arr = JSONArray(raw)
                if (arr.length() == 0) throw IllegalStateException("No active account found for $clean")
                val targetUid = arr.getJSONObject(0).getString("user_id")
                val profRaw = restClient.get("profiles?id=eq.$targetUid&select=*", token).getOrThrow()
                val prof = restClient.json.decodeFromString(ListSerializer(UserProfile.serializer()), profRaw).firstOrNull()
                    ?: throw IllegalStateException("Profile unavailable")
                _searchedProfile.value = prof
                prof
            }
    }

    suspend fun sendFriendRequestByCode(code: String): Result<Unit> {
        val token = authRepository.session.value?.accessToken
            ?: return Result.failure(IllegalStateException("Sign in required"))
        val payload = JSONObject().apply {
            put("action", "send_by_code")
            put("invite_code", code.trim().uppercase())
        }.toString()
        return restClient.invokeFunction("friend-actions", payload, token).map {
            refreshAll()
        }
    }

    suspend fun respondToRequest(requestId: String, accept: Boolean): Result<String?> {
        val token = authRepository.session.value?.accessToken
            ?: return Result.failure(IllegalStateException("Sign in required"))
        val payload = JSONObject().apply {
            put("action", if (accept) "accept" else "decline")
            put("request_id", requestId)
        }.toString()
        return restClient.invokeFunction("friend-actions", payload, token).map { raw ->
            refreshAll()
            JSONObject(raw).optString("conversation_id").takeIf { it.isNotBlank() }
        }
    }

    suspend fun cancelOutgoingRequest(requestId: String): Result<Unit> {
        val token = authRepository.session.value?.accessToken
            ?: return Result.failure(IllegalStateException("Sign in required"))
        val payload = JSONObject().apply {
            put("action", "cancel")
            put("request_id", requestId)
        }.toString()
        return restClient.invokeFunction("friend-actions", payload, token).map { refreshAll() }
    }

    suspend fun removeFriend(targetUserId: String): Result<Unit> {
        val token = authRepository.session.value?.accessToken
            ?: return Result.failure(IllegalStateException("Sign in required"))
        val payload = JSONObject().apply {
            put("action", "remove_friend")
            put("target_user_id", targetUserId)
        }.toString()
        return restClient.invokeFunction("friend-actions", payload, token).map { refreshAll() }
    }

    suspend fun blockUser(targetUserId: String, reason: String = ""): Result<Unit> {
        val auth = authRepository.session.value ?: return Result.failure(IllegalStateException("Sign in required"))
        val body = JSONObject().apply {
            put("blocker_id", auth.userId)
            put("blocked_id", targetUserId)
            put("reason", reason)
        }.toString()
        return restClient.post("blocked_users", body, auth.accessToken).map {
            removeFriend(targetUserId)
        }
    }

    suspend fun reportUser(targetUserId: String, category: String, details: String): Result<Unit> {
        val auth = authRepository.session.value ?: return Result.failure(IllegalStateException("Sign in required"))
        val body = JSONObject().apply {
            put("reporter_id", auth.userId)
            put("target_user_id", targetUserId)
            put("category", category)
            put("details", details.take(1000))
        }.toString()
        return restClient.post("reports", body, auth.accessToken).map { }
    }

    suspend fun refreshAll() {
        val auth = authRepository.session.value ?: return
        val uid = auth.userId
        val token = auth.accessToken

        restClient.get("friend_requests?receiver_id=eq.$uid&status=eq.pending&order=created_at.desc", token)
            .onSuccess { raw ->
                val reqs = restClient.json.decodeFromString(ListSerializer(FriendRequestDto.serializer()), raw)
                _incomingRequests.value = reqs.map { req ->
                    val prof = fetchProfileOrNull(req.senderId, token)
                    req.copy(senderProfile = prof)
                }
            }

        restClient.get("friend_requests?sender_id=eq.$uid&status=eq.pending&order=created_at.desc", token)
            .onSuccess { raw ->
                val reqs = restClient.json.decodeFromString(ListSerializer(FriendRequestDto.serializer()), raw)
                _outgoingRequests.value = reqs.map { req ->
                    val prof = fetchProfileOrNull(req.receiverId, token)
                    req.copy(receiverProfile = prof)
                }
            }

        restClient.get("friendships?or=(user_a.eq.$uid,user_b.eq.$uid)", token)
            .onSuccess { raw ->
                val arr = JSONArray(raw)
                val friendIds = (0 until arr.length()).map { idx ->
                    val obj = arr.getJSONObject(idx)
                    val a = obj.getString("user_a")
                    val b = obj.getString("user_b")
                    if (a == uid) b else a
                }
                _friends.value = friendIds.mapNotNull { fetchProfileOrNull(it, token) }
            }
    }

    private suspend fun fetchProfileOrNull(userId: String, token: String): UserProfile? {
        return restClient.get("profiles?id=eq.$userId&select=*", token).getOrNull()?.let { raw ->
            restClient.json.decodeFromString(ListSerializer(UserProfile.serializer()), raw).firstOrNull()
        }
    }
}
