package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.PreferencesManager
import com.example.data.local.UserPreferences
import com.example.data.model.AuthSession
import com.example.data.model.FriendRequestDto
import com.example.data.model.InviteCodeDto
import com.example.data.model.UserDeviceDto
import com.example.data.model.UserProfile
import com.example.data.repository.AuthRepository
import com.example.data.repository.FriendsRepository
import com.example.ui.theme.NexoraSoundEffects
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AuthFriendsViewModel(
    private val authRepository: AuthRepository,
    private val friendsRepository: FriendsRepository,
    private val preferencesManager: PreferencesManager
) : ViewModel() {

    val session: StateFlow<AuthSession?> = authRepository.session
    val profile: StateFlow<UserProfile?> = authRepository.profile
    val inviteCode: StateFlow<InviteCodeDto?> = authRepository.inviteCode
    val devices: StateFlow<List<UserDeviceDto>> = authRepository.devices
    val guestLocalMode: StateFlow<Boolean> = authRepository.guestLocalOnlyMode

    val friends: StateFlow<List<UserProfile>> = friendsRepository.friends
    val incomingRequests: StateFlow<List<FriendRequestDto>> = friendsRepository.incomingRequests
    val outgoingRequests: StateFlow<List<FriendRequestDto>> = friendsRepository.outgoingRequests
    val searchedProfile: StateFlow<UserProfile?> = friendsRepository.searchedProfile

    val preferences: StateFlow<UserPreferences> = preferencesManager.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, UserPreferences())

    private val _authLoading = MutableStateFlow(false)
    val authLoading: StateFlow<Boolean> = _authLoading.asStateFlow()

    private val _feedbackMessage = MutableStateFlow<String?>(null)
    val feedbackMessage: StateFlow<String?> = _feedbackMessage.asStateFlow()

    val isCloudConfigured: Boolean
        get() = authRepository.isCloudConfigured

    init {
        viewModelScope.launch {
            preferencesManager.preferencesFlow.collect { prefs ->
                NexoraSoundEffects.isMuted = prefs.isSoundMuted
            }
        }
        viewModelScope.launch {
            authRepository.restoreAndConnect()
            if (authRepository.session.value != null) {
                friendsRepository.refreshAll()
            }
        }
    }

    fun clearFeedback() {
        _feedbackMessage.value = null
    }

    fun signUp(email: String, password: String, fullName: String, username: String) {
        viewModelScope.launch {
            _authLoading.value = true
            authRepository.signUp(email, password, fullName, username)
                .onSuccess { msg -> _feedbackMessage.value = msg }
                .onFailure { err -> _feedbackMessage.value = err.message ?: "Sign up failed" }
            _authLoading.value = false
        }
    }

    fun signIn(email: String, password: String) {
        viewModelScope.launch {
            _authLoading.value = true
            authRepository.signIn(email, password)
                .onSuccess {
                    friendsRepository.refreshAll()
                    _feedbackMessage.value = null
                }
                .onFailure { err -> _feedbackMessage.value = err.message ?: "Sign in failed" }
            _authLoading.value = false
        }
    }

    fun sendPasswordReset(email: String) {
        viewModelScope.launch {
            _authLoading.value = true
            authRepository.sendPasswordReset(email)
                .onSuccess { _feedbackMessage.value = "Password reset link sent to $email" }
                .onFailure { err -> _feedbackMessage.value = err.message ?: "Could not send reset email" }
            _authLoading.value = false
        }
    }

    fun enterGuestLocalMode() {
        authRepository.enterLocalOnlyGuestMode()
    }

    fun exitGuestLocalMode() {
        authRepository.exitLocalOnlyGuestMode()
    }

    fun signOut() {
        viewModelScope.launch { authRepository.signOut() }
    }

    fun regenerateInviteCode() {
        viewModelScope.launch {
            authRepository.fetchOrRegenerateInviteCode(regenerate = true)
                .onSuccess { _feedbackMessage.value = "New invite code: ${it.code}" }
                .onFailure { _feedbackMessage.value = it.message }
        }
    }

    fun lookupFriendCode(code: String) {
        viewModelScope.launch {
            friendsRepository.lookupByInviteCode(code)
                .onFailure { _feedbackMessage.value = it.message }
        }
    }

    fun sendFriendRequest(code: String) {
        viewModelScope.launch {
            friendsRepository.sendFriendRequestByCode(code)
                .onSuccess {
                    NexoraSoundEffects.playSend()
                    _feedbackMessage.value = "Friend request sent"
                }
                .onFailure {
                    NexoraSoundEffects.playError()
                    _feedbackMessage.value = it.message
                }
        }
    }

    fun respondRequest(requestId: String, accept: Boolean) {
        viewModelScope.launch {
            friendsRepository.respondToRequest(requestId, accept)
                .onSuccess { _feedbackMessage.value = if (accept) "Friend added!" else "Request declined" }
                .onFailure { _feedbackMessage.value = it.message }
        }
    }

    fun cancelOutgoing(requestId: String) {
        viewModelScope.launch {
            friendsRepository.cancelOutgoingRequest(requestId)
        }
    }

    fun removeFriend(userId: String) {
        viewModelScope.launch {
            friendsRepository.removeFriend(userId)
                .onSuccess { _feedbackMessage.value = "Friend removed" }
        }
    }

    fun blockUser(userId: String) {
        viewModelScope.launch {
            friendsRepository.blockUser(userId, "User blocked via NEXORA")
                .onSuccess { _feedbackMessage.value = "User blocked" }
        }
    }

    fun reportUser(userId: String, category: String, details: String) {
        viewModelScope.launch {
            friendsRepository.reportUser(userId, category, details)
                .onSuccess { _feedbackMessage.value = "Report submitted" }
                .onFailure { _feedbackMessage.value = it.message }
        }
    }

    fun updateProfile(fullName: String, bio: String, presenceVis: String, avatarVis: String) {
        viewModelScope.launch {
            authRepository.updateProfile(fullName, bio, presenceVis, avatarVis)
                .onSuccess { _feedbackMessage.value = "Profile updated" }
                .onFailure { _feedbackMessage.value = it.message }
        }
    }

    fun revokeDevice(deviceRecordId: String) {
        viewModelScope.launch {
            authRepository.revokeDevice(deviceRecordId)
                .onSuccess { _feedbackMessage.value = "Device session revoked" }
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { preferencesManager.setThemeMode(mode) }
    }

    fun setLanguage(code: String) {
        viewModelScope.launch { preferencesManager.setLanguage(code) }
    }

    fun toggleSoundMute() {
        viewModelScope.launch {
            val next = !preferences.value.isSoundMuted
            NexoraSoundEffects.isMuted = next
            preferencesManager.setSoundMuted(next)
        }
    }

    fun setDataSaver(enabled: Boolean) {
        viewModelScope.launch { preferencesManager.setDataSaver(enabled) }
    }

    fun setReadReceipts(enabled: Boolean) {
        viewModelScope.launch { preferencesManager.setReadReceipts(enabled) }
    }

    fun setSmartDnd(enabled: Boolean) {
        viewModelScope.launch { preferencesManager.setSmartDnd(enabled) }
    }

    class Factory(
        private val authRepository: AuthRepository,
        private val friendsRepository: FriendsRepository,
        private val preferencesManager: PreferencesManager
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return AuthFriendsViewModel(authRepository, friendsRepository, preferencesManager) as T
        }
    }
}
