package com.example.data.repository

import android.os.Build
import com.example.data.local.PreferencesManager
import com.example.data.local.SecureTokenStore
import com.example.data.model.AuthSession
import com.example.data.model.InviteCodeDto
import com.example.data.model.UserDeviceDto
import com.example.data.model.UserProfile
import com.example.data.remote.SupabaseAuthClient
import com.example.data.remote.SupabaseConfig
import com.example.data.remote.SupabaseRealtimeClient
import com.example.data.remote.SupabaseRestClient
import com.example.security.CryptoManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.builtins.ListSerializer
import org.json.JSONObject

class AuthRepository(
    private val authClient: SupabaseAuthClient,
    private val restClient: SupabaseRestClient,
    private val realtimeClient: SupabaseRealtimeClient,
    private val tokenStore: SecureTokenStore,
    private val preferencesManager: PreferencesManager,
    private val cryptoManager: CryptoManager
) {
    private val _session = MutableStateFlow<AuthSession?>(tokenStore.loadSession())
    val session: StateFlow<AuthSession?> = _session.asStateFlow()

    private val _profile = MutableStateFlow<UserProfile?>(null)
    val profile: StateFlow<UserProfile?> = _profile.asStateFlow()

    private val _inviteCode = MutableStateFlow<InviteCodeDto?>(null)
    val inviteCode: StateFlow<InviteCodeDto?> = _inviteCode.asStateFlow()

    private val _devices = MutableStateFlow<List<UserDeviceDto>>(emptyList())
    val devices: StateFlow<List<UserDeviceDto>> = _devices.asStateFlow()

    private val _guestLocalOnlyMode = MutableStateFlow(false)
    val guestLocalOnlyMode: StateFlow<Boolean> = _guestLocalOnlyMode.asStateFlow()

    val isCloudConfigured: Boolean
        get() = SupabaseConfig.isConfigured

    fun enterLocalOnlyGuestMode() {
        _guestLocalOnlyMode.value = true
    }

    fun exitLocalOnlyGuestMode() {
        _guestLocalOnlyMode.value = false
    }

    suspend fun restoreAndConnect(): Result<Unit> {
        val current = tokenStore.loadSession() ?: return Result.success(Unit)
        val nowSec = System.currentTimeMillis() / 1000L
        val activeSession = if (current.expiresAtEpochSec - nowSec < 120L && current.refreshToken.isNotBlank()) {
            authClient.refreshSession(current.refreshToken).getOrElse {
                tokenStore.clearSession()
                _session.value = null
                return Result.failure(it)
            }.also { refreshed ->
                tokenStore.saveSession(refreshed)
                _session.value = refreshed
            }
        } else {
            _session.value = current
            current
        }

        realtimeClient.connect(activeSession.accessToken, activeSession.userId)
        loadProfileAndKeys(activeSession)
        return Result.success(Unit)
    }

    suspend fun signUp(email: String, password: String, fullName: String, username: String): Result<String> {
        if (username.trim().length < 3) return Result.failure(IllegalArgumentException("Username must be at least 3 characters"))
        if (password.length < 8) return Result.failure(IllegalArgumentException("Password must be at least 8 characters"))

        val res = authClient.signUp(email, password, fullName, username)
        return res.map { sessionOrNull ->
            if (sessionOrNull == null) {
                "Account created. Please check your email to verify your address before signing in."
            } else {
                tokenStore.saveSession(sessionOrNull)
                _session.value = sessionOrNull
                _guestLocalOnlyMode.value = false
                ensureProfileRow(sessionOrNull, fullName.trim(), username.trim().lowercase())
                realtimeClient.connect(sessionOrNull.accessToken, sessionOrNull.userId)
                loadProfileAndKeys(sessionOrNull)
                "Signed in as ${username.trim()}"
            }
        }
    }

    suspend fun signIn(email: String, password: String): Result<Unit> {
        return authClient.signIn(email, password).map { authSession ->
            tokenStore.saveSession(authSession)
            _session.value = authSession
            _guestLocalOnlyMode.value = false
            realtimeClient.connect(authSession.accessToken, authSession.userId)
            loadProfileAndKeys(authSession)
        }
    }

    suspend fun sendPasswordReset(email: String): Result<Unit> = authClient.sendPasswordRecovery(email)

    suspend fun signOut() {
        val token = _session.value?.accessToken
        if (token != null) {
            runCatching {
                val uid = _session.value?.userId
                if (uid != null) {
                    restClient.patch(
                        "profiles?id=eq.$uid",
                        JSONObject().put("is_online", false).toString(),
                        token
                    )
                }
                authClient.signOut(token)
            }
        }
        realtimeClient.disconnect()
        tokenStore.clearSession()
        _session.value = null
        _profile.value = null
        _inviteCode.value = null
        _devices.value = emptyList()
        _guestLocalOnlyMode.value = false
    }

    suspend fun loadProfileAndKeys(authSession: AuthSession) {
        val uid = authSession.userId
        val token = authSession.accessToken

        restClient.get("profiles?id=eq.$uid&select=*", token).onSuccess { jsonStr ->
            val list = restClient.json.decodeFromString(ListSerializer(UserProfile.serializer()), jsonStr)
            _profile.value = list.firstOrNull()
        }

        // Publish E2EE public bundle
        val bundle = cryptoManager.buildPublicBundle(uid)
        val bundleJson = restClient.json.encodeToString(com.example.data.model.E2eeKeyBundleDto.serializer(), bundle)
        restClient.post("e2ee_key_bundles", bundleJson, token, prefer = "resolution=merge-duplicates")

        // Register current device
        val deviceId = preferencesManager.getOrCreateDeviceId()
        val deviceBody = JSONObject().apply {
            put("user_id", uid)
            put("device_id", deviceId)
            put("device_name", "${Build.MANUFACTURER} ${Build.MODEL}")
            put("platform", "android")
            put("is_revoked", false)
        }.toString()
        restClient.post("user_devices?on_conflict=user_id,device_id", deviceBody, token, prefer = "resolution=merge-duplicates")

        // Fetch or generate NX-XXXX-XXXX invite code
        fetchOrRegenerateInviteCode(regenerate = false)
        refreshDevices()
    }

    private suspend fun ensureProfileRow(authSession: AuthSession, fullName: String, username: String) {
        val body = JSONObject().apply {
            put("id", authSession.userId)
            put("username", username)
            put("full_name", fullName)
            put("is_online", true)
        }.toString()
        restClient.post("profiles", body, authSession.accessToken, prefer = "resolution=merge-duplicates")
    }

    suspend fun fetchOrRegenerateInviteCode(regenerate: Boolean): Result<InviteCodeDto> {
        val token = _session.value?.accessToken ?: return Result.failure(IllegalStateException("Not signed in"))
        val body = JSONObject().put("regenerate", regenerate).toString()
        return restClient.invokeFunction("invite-code", body, token).map { raw ->
            val dto = restClient.json.decodeFromString(InviteCodeDto.serializer(), raw)
            _inviteCode.value = dto
            dto
        }
    }

    suspend fun updateProfile(fullName: String, bio: String, presenceVis: String, avatarVis: String): Result<UserProfile> {
        val auth = _session.value ?: return Result.failure(IllegalStateException("Not signed in"))
        val body = JSONObject().apply {
            put("full_name", fullName.trim())
            put("bio", bio.trim())
            put("presence_visibility", presenceVis)
            put("avatar_visibility", avatarVis)
        }.toString()
        return restClient.patch("profiles?id=eq.${auth.userId}", body, auth.accessToken).map { raw ->
            val updated = restClient.json.decodeFromString(ListSerializer(UserProfile.serializer()), raw).first()
            _profile.value = updated
            updated
        }
    }

    suspend fun refreshDevices() {
        val auth = _session.value ?: return
        restClient.get("user_devices?user_id=eq.${auth.userId}&order=last_active_at.desc", auth.accessToken)
            .onSuccess { raw ->
                _devices.value = restClient.json.decodeFromString(ListSerializer(UserDeviceDto.serializer()), raw)
            }
    }

    suspend fun revokeDevice(deviceRecordId: String): Result<Unit> {
        val auth = _session.value ?: return Result.failure(IllegalStateException("Not signed in"))
        return restClient.patch(
            "user_devices?id=eq.$deviceRecordId&user_id=eq.${auth.userId}",
            JSONObject().put("is_revoked", true).toString(),
            auth.accessToken
        ).map { refreshDevices() }
    }

    suspend fun updateFcmToken(fcmToken: String) {
        val auth = _session.value ?: return
        val deviceId = preferencesManager.getOrCreateDeviceId()
        val body = JSONObject().put("fcm_token", fcmToken).toString()
        restClient.patch(
            "user_devices?user_id=eq.${auth.userId}&device_id=eq.$deviceId",
            body,
            auth.accessToken
        )
    }
}
