package com.example.ui.viewmodel

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.calls.ActiveCallUiState
import com.example.calls.WebRtcCallManager
import com.example.data.local.CallHistoryEntity
import com.example.data.local.NearbyTransferEntity
import com.example.data.local.NetGuardDao
import com.example.data.local.NetGuardLogEntity
import com.example.data.local.PreferencesManager
import com.example.data.model.DohProvider
import com.example.nearby.NearbyBridgeManager
import com.example.nearby.NearbyPeer
import com.example.network.LiveNetworkSnapshot
import com.example.network.NetGuardDnsProvider
import com.example.network.NexoraNetGuardVpnService
import com.example.shizuku.ShizukuManager
import com.example.shizuku.ShizukuProofEntry
import com.example.shizuku.ShizukuSelfCheck
import com.example.shizuku.ShizukuState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SystemToolsViewModel(
    private val appContext: Context,
    private val nearbyManager: NearbyBridgeManager,
    private val callManager: WebRtcCallManager,
    private val netGuardDnsProvider: NetGuardDnsProvider,
    netGuardDao: NetGuardDao,
    private val preferencesManager: PreferencesManager,
    private val shizukuManager: ShizukuManager
) : ViewModel() {

    // Nearby Air
    val nearbyPeers: StateFlow<List<NearbyPeer>> = nearbyManager.peers
    val nearbyScanning: StateFlow<Boolean> = nearbyManager.isScanning
    val nearbyAdvertising: StateFlow<Boolean> = nearbyManager.isAdvertising
    val nearbyStatus: StateFlow<String> = nearbyManager.statusMessage
    val nearbyMessages: StateFlow<List<Pair<String, String>>> = nearbyManager.incomingMessages
    val nearbyHistory: StateFlow<List<NearbyTransferEntity>> = nearbyManager.transferHistory
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // WebRTC Calls
    val activeCall: StateFlow<ActiveCallUiState> = callManager.activeCall
    val callHistory: StateFlow<List<CallHistoryEntity>> = callManager.callHistory
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Net Guard
    val netGuardLogs: StateFlow<List<NetGuardLogEntity>> = netGuardDao.observeLogs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val vpnRunning: StateFlow<Boolean> = NexoraNetGuardVpnService.isRunning
    val queriesProtected: StateFlow<Int> = NexoraNetGuardVpnService.queriesProtected

    private val _liveSnapshot = MutableStateFlow(netGuardDnsProvider.getLiveSnapshot())
    val liveSnapshot: StateFlow<LiveNetworkSnapshot> = _liveSnapshot.asStateFlow()

    private val _diagnosticRunning = MutableStateFlow(false)
    val diagnosticRunning: StateFlow<Boolean> = _diagnosticRunning.asStateFlow()

    // Shizuku
    val shizukuState: StateFlow<ShizukuState> = shizukuManager.state
    val shizukuProofs: StateFlow<List<ShizukuProofEntry>> = shizukuManager.proofLogs
    val shizukuSelfCheck: StateFlow<ShizukuSelfCheck> = shizukuManager.selfCheck

    init {
        viewModelScope.launch {
            preferencesManager.preferencesFlow.collect { prefs ->
                netGuardDnsProvider.currentProvider = prefs.dohProvider
            }
        }
    }

    fun isBluetoothReady() = nearbyManager.isBluetoothEnabled()
    fun isWifiDirectReady() = nearbyManager.isWifiDirectSupported()

    fun startNearby(deviceName: String) = nearbyManager.startAdvertisingAndDiscovery(deviceName)
    fun stopNearby() = nearbyManager.stopAll()
    fun requestNearbyPair(localName: String, peer: NearbyPeer) = nearbyManager.requestPairing(localName, peer)
    fun approveNearbyPair(endpointId: String) = nearbyManager.approvePairing(endpointId)
    fun rejectNearbyPair(endpointId: String) = nearbyManager.rejectPairing(endpointId)
    fun sendNearbyMessage(peer: NearbyPeer, text: String) = nearbyManager.sendOfflineText(peer, text)

    fun startCall(peerUserId: String, peerName: String, isVideo: Boolean) {
        viewModelScope.launch { callManager.startOutgoingCall(peerUserId, peerName, isVideo) }
    }

    fun acceptCall() {
        viewModelScope.launch { callManager.acceptIncomingCall() }
    }

    fun hangUpCall() {
        viewModelScope.launch { callManager.hangUpOrReject() }
    }

    fun toggleCallMute() = callManager.toggleMute()
    fun toggleCallSpeaker() = callManager.toggleSpeaker()
    fun toggleCallCamera() = callManager.toggleCamera()
    fun resetCall() = callManager.resetCallState()

    fun refreshNetworkSnapshot() {
        _liveSnapshot.value = netGuardDnsProvider.getLiveSnapshot()
    }

    fun setDohProvider(provider: DohProvider) {
        netGuardDnsProvider.currentProvider = provider
        viewModelScope.launch { preferencesManager.setDohProvider(provider) }
    }

    fun runNetGuardDiagnostic(phase: String) {
        viewModelScope.launch {
            _diagnosticRunning.value = true
            _liveSnapshot.value = netGuardDnsProvider.getLiveSnapshot()
            netGuardDnsProvider.runDiagnostic(phase, vpnRunning.value)
            _diagnosticRunning.value = false
        }
    }

    fun startNetGuardVpn(dohProvider: DohProvider) {
        val intent = Intent(appContext, NexoraNetGuardVpnService::class.java).apply {
            action = NexoraNetGuardVpnService.ACTION_START
            putExtra(NexoraNetGuardVpnService.EXTRA_DOH_URL, dohProvider.endpoint.ifBlank { DohProvider.CLOUDFLARE.endpoint })
        }
        runCatching { ContextCompat.startForegroundService(appContext, intent) }
        viewModelScope.launch { preferencesManager.setNetGuardVpnEnabled(true) }
    }

    fun stopNetGuardVpn() {
        val intent = Intent(appContext, NexoraNetGuardVpnService::class.java).apply {
            action = NexoraNetGuardVpnService.ACTION_STOP
        }
        runCatching { appContext.startService(intent) }
        viewModelScope.launch { preferencesManager.setNetGuardVpnEnabled(false) }
    }

    fun refreshShizuku() = shizukuManager.evaluateAndBind()
    fun requestShizukuPermission() = shizukuManager.requestShizukuPermission()
    fun applyShizukuDeliveryOpt() = shizukuManager.applyDeliveryOptimization()
    fun runShizukuNetDiag() = shizukuManager.runNetworkDiagnostics()

    class Factory(
        private val appContext: Context,
        private val nearbyManager: NearbyBridgeManager,
        private val callManager: WebRtcCallManager,
        private val netGuardDnsProvider: NetGuardDnsProvider,
        private val netGuardDao: NetGuardDao,
        private val preferencesManager: PreferencesManager,
        private val shizukuManager: ShizukuManager
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SystemToolsViewModel(
                appContext,
                nearbyManager,
                callManager,
                netGuardDnsProvider,
                netGuardDao,
                preferencesManager,
                shizukuManager
            ) as T
        }
    }
}
