package com.example.ui.navigation

import kotlinx.serialization.Serializable

@Serializable object WelcomeAuthRoute
@Serializable object ChatsListRoute
@Serializable object CallsRoute
@Serializable object GroupsChannelsRoute
@Serializable object ProfileRoute
@Serializable data class ChatRoomRoute(val conversationId: String, val title: String, val peerUserId: String? = null)
@Serializable object AddFriendRoute
@Serializable data class MediaPickerRoute(val conversationId: String)
@Serializable object SettingsRoute
@Serializable object NexoraAirRoute
@Serializable object TransferManagerRoute
@Serializable object NetGuardShizukuRoute
