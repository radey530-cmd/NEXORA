package com.example.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class UserProfile(
    val id: String,
    val username: String,
    @SerialName("full_name") val fullName: String,
    val bio: String = "",
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("is_online") val isOnline: Boolean = false,
    @SerialName("last_seen") val lastSeen: String = "",
    @SerialName("presence_visibility") val presenceVisibility: String = "contacts",
    @SerialName("avatar_visibility") val avatarVisibility: String = "everyone"
)

@Serializable
data class InviteCodeDto(
    val code: String,
    @SerialName("created_at") val createdAt: String = ""
)

@Serializable
data class UserDeviceDto(
    val id: String,
    @SerialName("user_id") val userId: String,
    @SerialName("device_id") val deviceId: String,
    @SerialName("device_name") val deviceName: String,
    val platform: String = "android",
    @SerialName("is_revoked") val isRevoked: Boolean = false,
    @SerialName("last_active_at") val lastActiveAt: String = ""
)

@Serializable
data class FriendRequestDto(
    val id: String,
    @SerialName("sender_id") val senderId: String,
    @SerialName("receiver_id") val receiverId: String,
    @SerialName("invite_code_used") val inviteCodeUsed: String? = null,
    val status: String = "pending",
    @SerialName("created_at") val createdAt: String = "",
    val senderProfile: UserProfile? = null,
    val receiverProfile: UserProfile? = null
)

@Serializable
data class ConversationDto(
    val id: String,
    val type: String, // direct | group | channel
    val title: String? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("is_encrypted") val isEncrypted: Boolean = true,
    @SerialName("disappear_seconds") val disappearSeconds: Int? = null,
    @SerialName("created_by") val createdBy: String? = null,
    @SerialName("updated_at") val updatedAt: String = ""
)

@Serializable
data class MessageDto(
    val id: String,
    @SerialName("client_uuid") val clientUuid: String,
    @SerialName("conversation_id") val conversationId: String,
    @SerialName("sender_id") val senderId: String,
    @SerialName("message_type") val messageType: String = "text",
    val ciphertext: String,
    @SerialName("reply_to_message_id") val replyToMessageId: String? = null,
    @SerialName("forwarded_from_id") val forwardedFromId: String? = null,
    @SerialName("is_pinned") val isPinned: Boolean = false,
    @SerialName("is_edited") val isEdited: Boolean = false,
    @SerialName("deleted_for_everyone") val deletedForEveryone: Boolean = false,
    @SerialName("deleted_at") val deletedAt: String? = null,
    @SerialName("expires_at") val expiresAt: String? = null,
    @SerialName("created_at") val createdAt: String = "",
    @SerialName("updated_at") val updatedAt: String = ""
)

@Serializable
data class E2eeKeyBundleDto(
    @SerialName("user_id") val userId: String,
    @SerialName("identity_public_key") val identityPublicKey: String,
    @SerialName("signing_public_key") val signingPublicKey: String,
    @SerialName("signed_prekey_public") val signedPrekeyPublic: String,
    @SerialName("signed_prekey_signature") val signedPrekeySignature: String
)

@Serializable
data class GroupSummaryDto(
    val id: String,
    val name: String,
    val description: String = "",
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("invite_token") val inviteToken: String? = null,
    @SerialName("only_admins_can_post") val onlyAdminsCanPost: Boolean = false,
    val memberCount: Int = 1,
    val isChannel: Boolean = false,
    val isPublic: Boolean = false
)

@Serializable
data class CallSessionDto(
    val id: String,
    @SerialName("conversation_id") val conversationId: String? = null,
    @SerialName("caller_id") val callerId: String,
    @SerialName("callee_id") val calleeId: String,
    @SerialName("call_type") val callType: String = "audio",
    val status: String = "ringing",
    @SerialName("sdp_offer") val sdpOffer: String? = null,
    @SerialName("sdp_answer") val sdpAnswer: String? = null,
    @SerialName("started_at") val startedAt: String = "",
    @SerialName("ended_at") val endedAt: String? = null
)

@Serializable
data class AuthSession(
    val accessToken: String,
    val refreshToken: String,
    val userId: String,
    val email: String,
    val expiresAtEpochSec: Long
)

enum class ConversationFilter { ALL, GROUPS, CHANNELS }
enum class MessageDeliveryStatus { PENDING, SENDING, SENT, DELIVERED, READ, FAILED, SCHEDULED }
enum class AttachmentKind { PHOTO, VIDEO, AUDIO, FILE }
enum class DohProvider(val label: String, val endpoint: String) {
    CLOUDFLARE("Cloudflare 1.1.1.1", "https://cloudflare-dns.com/dns-query"),
    QUAD9("Quad9 9.9.9.9", "https://dns.quad9.net/dns-query"),
    SYSTEM("System DNS", "")
}
