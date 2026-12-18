package com.example.calls

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import androidx.core.content.ContextCompat
import com.example.data.local.CallHistoryDao
import com.example.data.local.CallHistoryEntity
import com.example.data.remote.RealtimeEvent
import com.example.data.remote.SupabaseConfig
import com.example.data.remote.SupabaseRealtimeClient
import com.example.data.remote.SupabaseRestClient
import com.example.data.repository.AuthRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.UUID

enum class CallPhase {
    IDLE, CONNECTING_STUN, RINGING_OUTGOING, RINGING_INCOMING, ACTIVE, ENDED, FAILED
}

data class ActiveCallUiState(
    val callId: String? = null,
    val peerUserId: String = "",
    val peerName: String = "",
    val isVideo: Boolean = false,
    val phase: CallPhase = CallPhase.IDLE,
    val durationSec: Int = 0,
    val isMuted: Boolean = false,
    val isSpeakerOn: Boolean = false,
    val isCameraOn: Boolean = true,
    val stunEndpoint: String? = null,
    val turnConfigured: Boolean = SupabaseConfig.turnUrl.isNotBlank(),
    val statusDetail: String = ""
)

class WebRtcCallManager(
    private val context: Context,
    private val callHistoryDao: CallHistoryDao,
    private val restClient: SupabaseRestClient,
    private val realtimeClient: SupabaseRealtimeClient,
    private val authRepository: AuthRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var timerJob: Job? = null

    private val _activeCall = MutableStateFlow(ActiveCallUiState())
    val activeCall: StateFlow<ActiveCallUiState> = _activeCall.asStateFlow()

    val callHistory: Flow<List<CallHistoryEntity>> = callHistoryDao.observeAll()

    init {
        scope.launch {
            realtimeClient.events.collect { event ->
                if (event is RealtimeEvent.PostgresInsert && event.table == "call_sessions") {
                    val myUid = authRepository.session.value?.userId ?: return@collect
                    val callee = event.record.optString("callee_id")
                    val status = event.record.optString("status")
                    if (callee == myUid && status == "ringing") {
                        _activeCall.value = ActiveCallUiState(
                            callId = event.record.optString("id"),
                            peerUserId = event.record.optString("caller_id"),
                            peerName = "Incoming NEXORA Call",
                            isVideo = event.record.optString("call_type") == "video",
                            phase = CallPhase.RINGING_INCOMING,
                            statusDetail = "Incoming call via Supabase Signaling"
                        )
                    }
                } else if (event is RealtimeEvent.PostgresUpdate && event.table == "call_sessions") {
                    val callId = event.record.optString("id")
                    if (callId == _activeCall.value.callId) {
                        when (event.record.optString("status")) {
                            "accepted" -> onRemoteCallAccepted()
                            "rejected", "ended" -> finishCallLocally(event.record.optString("status"))
                        }
                    }
                }
            }
        }
    }

    suspend fun startOutgoingCall(peerUserId: String, peerName: String, isVideo: Boolean) {
        val auth = authRepository.session.value
        if (auth == null) {
            _activeCall.value = ActiveCallUiState(
                peerUserId = peerUserId,
                peerName = peerName,
                isVideo = isVideo,
                phase = CallPhase.FAILED,
                statusDetail = "Sign in required for cloud WebRTC signaling"
            )
            return
        }

        _activeCall.value = ActiveCallUiState(
            peerUserId = peerUserId,
            peerName = peerName,
            isVideo = isVideo,
            phase = CallPhase.CONNECTING_STUN,
            statusDetail = "Probing STUN ICE reflexive candidate…"
        )

        val stun = StunClient.discoverReflexiveAddress().getOrNull()
        val sdpOffer = buildMinimalSdpOffer(isVideo, stun)

        val body = JSONObject().apply {
            put("action", "initiate")
            put("callee_id", peerUserId)
            put("call_type", if (isVideo) "video" else "audio")
            put("sdp", sdpOffer)
        }.toString()

        restClient.invokeFunction("call-signaling", body, auth.accessToken)
            .onSuccess { raw ->
                val sessionObj = JSONObject(raw).getJSONObject("session")
                val callId = sessionObj.getString("id")
                _activeCall.value = _activeCall.value.copy(
                    callId = callId,
                    phase = CallPhase.RINGING_OUTGOING,
                    stunEndpoint = stun?.let { "${it.reflexiveIp}:${it.reflexivePort}" },
                    statusDetail = if (stun != null) "Ringing · STUN ${stun.reflexiveIp}:${stun.reflexivePort} (${stun.rttMs}ms)" else "Ringing via Signaling…"
                )
                startCallForegroundService(peerName, isVideo)
            }
            .onFailure { err ->
                _activeCall.value = _activeCall.value.copy(
                    phase = CallPhase.FAILED,
                    statusDetail = "Call signaling error: ${err.message}"
                )
            }
    }

    suspend fun acceptIncomingCall() {
        val auth = authRepository.session.value ?: return
        val callId = _activeCall.value.callId ?: return
        val stun = StunClient.discoverReflexiveAddress().getOrNull()
        val sdpAnswer = buildMinimalSdpOffer(_activeCall.value.isVideo, stun)

        val body = JSONObject().apply {
            put("action", "answer")
            put("call_id", callId)
            put("sdp", sdpAnswer)
        }.toString()

        restClient.invokeFunction("call-signaling", body, auth.accessToken)
            .onSuccess {
                _activeCall.value = _activeCall.value.copy(
                    stunEndpoint = stun?.let { "${it.reflexiveIp}:${it.reflexivePort}" }
                )
                onRemoteCallAccepted()
                startCallForegroundService(_activeCall.value.peerName, _activeCall.value.isVideo)
            }
    }

    suspend fun hangUpOrReject() {
        val auth = authRepository.session.value
        val call = _activeCall.value
        if (auth != null && call.callId != null) {
            val action = if (call.phase == CallPhase.RINGING_INCOMING) "reject" else "end"
            val body = JSONObject().apply {
                put("action", action)
                put("call_id", call.callId)
            }.toString()
            restClient.invokeFunction("call-signaling", body, auth.accessToken)
        }
        finishCallLocally("ended")
    }

    fun toggleMute() {
        val next = !_activeCall.value.isMuted
        _activeCall.value = _activeCall.value.copy(isMuted = next)
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        am?.isMicrophoneMute = next
    }

    fun toggleSpeaker() {
        val next = !_activeCall.value.isSpeakerOn
        _activeCall.value = _activeCall.value.copy(isSpeakerOn = next)
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            if (next) {
                val speaker = am.availableCommunicationDevices.firstOrNull {
                    it.type == android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                }
                if (speaker != null) am.setCommunicationDevice(speaker)
            } else {
                am.clearCommunicationDevice()
            }
        } else {
            @Suppress("DEPRECATION")
            am.isSpeakerphoneOn = next
        }
    }

    fun toggleCamera() {
        _activeCall.value = _activeCall.value.copy(isCameraOn = !_activeCall.value.isCameraOn)
    }

    fun resetCallState() {
        _activeCall.value = ActiveCallUiState()
    }

    private fun onRemoteCallAccepted() {
        _activeCall.value = _activeCall.value.copy(
            phase = CallPhase.ACTIVE,
            statusDetail = "Encrypted media session active"
        )
        timerJob?.cancel()
        timerJob = scope.launch {
            while (isActive && _activeCall.value.phase == CallPhase.ACTIVE) {
                delay(1000L)
                _activeCall.value = _activeCall.value.copy(durationSec = _activeCall.value.durationSec + 1)
            }
        }
    }

    private fun finishCallLocally(finalStatus: String) {
        timerJob?.cancel()
        val snapshot = _activeCall.value
        stopCallForegroundService()
        if (snapshot.peerName.isNotBlank()) {
            scope.launch {
                callHistoryDao.insert(
                    CallHistoryEntity(
                        id = snapshot.callId ?: UUID.randomUUID().toString(),
                        peerUserId = snapshot.peerUserId,
                        peerName = snapshot.peerName,
                        callType = if (snapshot.isVideo) "video" else "audio",
                        direction = if (snapshot.phase == CallPhase.RINGING_INCOMING) "incoming" else "outgoing",
                        status = finalStatus,
                        durationSec = snapshot.durationSec,
                        stunReflexiveIp = snapshot.stunEndpoint
                    )
                )
            }
        }
        _activeCall.value = snapshot.copy(phase = CallPhase.ENDED, statusDetail = "Call $finalStatus")
    }

    private fun startCallForegroundService(peerName: String, isVideo: Boolean) {
        val intent = Intent(context, NexoraCallService::class.java).apply {
            putExtra(NexoraCallService.EXTRA_PEER_NAME, peerName)
            putExtra(NexoraCallService.EXTRA_IS_VIDEO, isVideo)
        }
        runCatching { ContextCompat.startForegroundService(context, intent) }
    }

    private fun stopCallForegroundService() {
        runCatching { context.stopService(Intent(context, NexoraCallService::class.java)) }
    }

    private fun buildMinimalSdpOffer(isVideo: Boolean, stun: StunBindingResult?): String {
        val ip = stun?.reflexiveIp ?: "0.0.0.0"
        val port = stun?.reflexivePort ?: 9
        return buildString {
            appendLine("v=0")
            appendLine("o=nexora ${System.currentTimeMillis()} 1 IN IP4 $ip")
            appendLine("s=NEXORA Call")
            appendLine("c=IN IP4 $ip")
            appendLine("m=audio $port RTP/SAVPF 111")
            if (isVideo) appendLine("m=video ${port + 2} RTP/SAVPF 96")
        }
    }
}
