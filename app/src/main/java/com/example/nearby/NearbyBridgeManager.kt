package com.example.nearby

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.net.wifi.p2p.WifiP2pManager
import com.example.data.local.NearbyDao
import com.example.data.local.NearbyTransferEntity
import com.example.security.CryptoManager
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.AdvertisingOptions
import com.google.android.gms.nearby.connection.ConnectionInfo
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback
import com.google.android.gms.nearby.connection.ConnectionResolution
import com.google.android.gms.nearby.connection.ConnectionsStatusCodes
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo
import com.google.android.gms.nearby.connection.DiscoveryOptions
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback
import com.google.android.gms.nearby.connection.Payload
import com.google.android.gms.nearby.connection.PayloadCallback
import com.google.android.gms.nearby.connection.PayloadTransferUpdate
import com.google.android.gms.nearby.connection.Strategy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

data class NearbyPeer(
    val endpointId: String,
    val displayName: String,
    val transport: String,
    val authDigits: String = "",
    val state: PeerConnectionState = PeerConnectionState.DISCOVERED
)

enum class PeerConnectionState {
    DISCOVERED, AWAITING_APPROVAL, CONNECTED
}

/**
 * NEXORA AIR Offline Bridge:
 * Combines Google Play Services Nearby Connections (BLE + Wi-Fi Direct / Hotspot)
 * with Bluetooth & Wi-Fi P2P hardware readiness checks and explicit user pairing approval.
 * Truth rule: connects ONLY to physically nearby devices within radio range.
 */
class NearbyBridgeManager(
    private val context: Context,
    private val nearbyDao: NearbyDao,
    private val cryptoManager: CryptoManager
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val connectionsClient by lazy { Nearby.getConnectionsClient(context) }

    private val _peers = MutableStateFlow<List<NearbyPeer>>(emptyList())
    val peers: StateFlow<List<NearbyPeer>> = _peers.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _isAdvertising = MutableStateFlow(false)
    val isAdvertising: StateFlow<Boolean> = _isAdvertising.asStateFlow()

    private val _statusMessage = MutableStateFlow("Ready for local nearby discovery")
    val statusMessage: StateFlow<String> = _statusMessage.asStateFlow()

    private val _incomingMessages = MutableStateFlow<List<Pair<String, String>>>(emptyList())
    val incomingMessages: StateFlow<List<Pair<String, String>>> = _incomingMessages.asStateFlow()

    val transferHistory: Flow<List<NearbyTransferEntity>> = nearbyDao.observeTransfers()

    fun isBluetoothEnabled(): Boolean {
        val bm = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        return bm?.adapter?.isEnabled == true
    }

    fun isWifiDirectSupported(): Boolean {
        return context.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager != null
    }

    private val payloadCallback = object : PayloadCallback() {
        override fun onPayloadReceived(endpointId: String, payload: Payload) {
            if (payload.type == Payload.Type.BYTES) {
                val rawBytes = payload.asBytes() ?: return
                val sessionKey = cryptoManager.deriveConversationKey(null)
                val decoded = cryptoManager.decryptMessage(
                    String(rawBytes, Charsets.UTF_8),
                    sessionKey,
                    endpointId
                )
                val peerName = _peers.value.firstOrNull { it.endpointId == endpointId }?.displayName ?: endpointId
                _incomingMessages.value = _incomingMessages.value + (peerName to decoded)
                scope.launch {
                    nearbyDao.insert(
                        NearbyTransferEntity(
                            id = UUID.randomUUID().toString(),
                            peerName = peerName,
                            transport = "NEARBY_CONNECTIONS",
                            payloadTitle = decoded.take(64),
                            sizeBytes = rawBytes.size.toLong(),
                            direction = "RECEIVED",
                            encrypted = true
                        )
                    )
                }
            }
        }

        override fun onPayloadTransferUpdate(endpointId: String, update: PayloadTransferUpdate) = Unit
    }

    private val lifecycleCallback = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(endpointId: String, info: ConnectionInfo) {
            updatePeer(
                NearbyPeer(
                    endpointId = endpointId,
                    displayName = info.endpointName,
                    transport = "Nearby (BLE/Wi-Fi Direct)",
                    authDigits = info.authenticationDigits,
                    state = PeerConnectionState.AWAITING_APPROVAL
                )
            )
            _statusMessage.value = "Approve pairing PIN ${info.authenticationDigits} with ${info.endpointName}"
        }

        override fun onConnectionResult(endpointId: String, result: ConnectionResolution) {
            if (result.status.statusCode == ConnectionsStatusCodes.STATUS_OK) {
                val existing = _peers.value.firstOrNull { it.endpointId == endpointId }
                if (existing != null) {
                    updatePeer(existing.copy(state = PeerConnectionState.CONNECTED))
                }
                _statusMessage.value = "Connected securely to nearby device"
            } else {
                _peers.value = _peers.value.filterNot { it.endpointId == endpointId }
                _statusMessage.value = "Connection declined or failed (${result.status.statusCode})"
            }
        }

        override fun onDisconnected(endpointId: String) {
            _peers.value = _peers.value.filterNot { it.endpointId == endpointId }
            _statusMessage.value = "Nearby peer disconnected"
        }
    }

    fun startAdvertisingAndDiscovery(localDeviceName: String) {
        val serviceId = "${context.packageName}.nexora_air"
        val advOpts = AdvertisingOptions.Builder().setStrategy(Strategy.P2P_POINT_TO_POINT).build()
        val discOpts = DiscoveryOptions.Builder().setStrategy(Strategy.P2P_POINT_TO_POINT).build()

        connectionsClient.startAdvertising(localDeviceName, serviceId, lifecycleCallback, advOpts)
            .addOnSuccessListener {
                _isAdvertising.value = true
                _statusMessage.value = "Broadcasting NEXORA AIR nearby…"
            }
            .addOnFailureListener { e ->
                _isAdvertising.value = false
                _statusMessage.value = "Nearby broadcast unavailable: ${e.localizedMessage}"
            }

        connectionsClient.startDiscovery(
            serviceId,
            object : EndpointDiscoveryCallback() {
                override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
                    updatePeer(
                        NearbyPeer(
                            endpointId = endpointId,
                            displayName = info.endpointName,
                            transport = "Nearby (BLE/Wi-Fi Direct)"
                        )
                    )
                }

                override fun onEndpointLost(endpointId: String) {
                    _peers.value = _peers.value.filterNot { it.endpointId == endpointId }
                }
            },
            discOpts
        ).addOnSuccessListener {
            _isScanning.value = true
        }.addOnFailureListener { e ->
            _isScanning.value = false
            _statusMessage.value = "Nearby scan error: ${e.localizedMessage}"
        }
    }

    fun requestPairing(localName: String, peer: NearbyPeer) {
        connectionsClient.requestConnection(localName, peer.endpointId, lifecycleCallback)
            .addOnFailureListener { e ->
                _statusMessage.value = "Pairing request failed: ${e.localizedMessage}"
            }
    }

    fun approvePairing(endpointId: String) {
        connectionsClient.acceptConnection(endpointId, payloadCallback)
    }

    fun rejectPairing(endpointId: String) {
        connectionsClient.rejectConnection(endpointId)
        _peers.value = _peers.value.filterNot { it.endpointId == endpointId }
    }

    fun sendOfflineText(peer: NearbyPeer, text: String) {
        val sessionKey = cryptoManager.deriveConversationKey(null)
        val encrypted = cryptoManager.encryptMessage(text, sessionKey, peer.endpointId)
        val bytes = encrypted.toByteArray(Charsets.UTF_8)
        connectionsClient.sendPayload(peer.endpointId, Payload.fromBytes(bytes))
        scope.launch {
            nearbyDao.insert(
                NearbyTransferEntity(
                    id = UUID.randomUUID().toString(),
                    peerName = peer.displayName,
                    transport = "NEARBY_CONNECTIONS",
                    payloadTitle = text.take(64),
                    sizeBytes = bytes.size.toLong(),
                    direction = "SENT",
                    encrypted = true
                )
            )
        }
    }

    @SuppressLint("MissingPermission")
    fun stopAll() {
        runCatching {
            connectionsClient.stopAdvertising()
            connectionsClient.stopDiscovery()
            connectionsClient.stopAllEndpoints()
        }
        _isScanning.value = false
        _isAdvertising.value = false
        _peers.value = emptyList()
    }

    private fun updatePeer(peer: NearbyPeer) {
        val current = _peers.value.filterNot { it.endpointId == peer.endpointId }
        _peers.value = current + peer
    }
}
