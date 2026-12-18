package com.example.ui.screens

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.NearbyTransferEntity
import com.example.nearby.NearbyPeer
import com.example.nearby.PeerConnectionState
import com.example.permissions.PermissionManager
import com.example.ui.components.NexoraTopBar
import com.example.ui.theme.LocalNexoraColors
import com.example.ui.theme.NexoraCyan
import com.example.ui.theme.NexoraEmeraldNeon
import com.example.ui.theme.NexoraEmeraldPrimary

@Composable
fun NexoraAirScreen(
    peers: List<NearbyPeer>,
    isScanning: Boolean,
    statusMessage: String,
    incomingMessages: List<Pair<String, String>>,
    transferHistory: List<NearbyTransferEntity>,
    bluetoothReady: Boolean,
    wifiDirectReady: Boolean,
    isSoundMuted: Boolean,
    onToggleSoundMute: () -> Unit,
    onBack: () -> Unit,
    onStartNearby: (String) -> Unit,
    onStopNearby: () -> Unit,
    onRequestPair: (String, NearbyPeer) -> Unit,
    onApprovePair: (String) -> Unit,
    onRejectPair: (String) -> Unit,
    onSendOfflineText: (NearbyPeer, String) -> Unit
) {
    val context = LocalContext.current
    val ext = LocalNexoraColors.current
    val localName = remember { "${Build.MANUFACTURER} ${Build.MODEL}" }
    var offlineDraft by remember { mutableStateOf("") }

    val nearbyPermsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants.values.all { it }) {
            onStartNearby(localName)
        }
    }

    val pulse = rememberInfiniteTransition(label = "radar").animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Restart),
        label = "radarScale"
    )

    Column(modifier = Modifier.fillMaxSize()) {
        NexoraTopBar(
            title = stringResource(R.string.nexora_air),
            subtitle = "Bluetooth · Wi-Fi Direct · Nearby Connections",
            onBack = onBack,
            isSoundMuted = isSoundMuted,
            onToggleSoundMute = onToggleSoundMute
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(modifier = Modifier.size(160.dp), contentAlignment = Alignment.Center) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val r = size.minDimension / 2f
                                drawCircle(
                                    color = NexoraEmeraldNeon.copy(alpha = if (isScanning) 1f - pulse.value else 0.35f),
                                    radius = r * (if (isScanning) pulse.value else 0.85f),
                                    style = Stroke(width = 4f)
                                )
                                drawCircle(
                                    color = NexoraCyan.copy(alpha = 0.3f),
                                    radius = r * 0.55f,
                                    style = Stroke(width = 2.5f)
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.WifiTethering,
                                contentDescription = null,
                                tint = NexoraEmeraldNeon,
                                modifier = Modifier.size(48.dp)
                            )
                        }

                        Text(
                            text = stringResource(R.string.nearby_desc),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.nearby_honest_note),
                            style = MaterialTheme.typography.bodyMedium,
                            color = ext.warning
                        )
                        Spacer(Modifier.height(10.dp))

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceVariant) {
                                Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.Bluetooth, null, tint = if (bluetoothReady) NexoraEmeraldNeon else ext.warning, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (bluetoothReady) "BT Ready" else "BT Off", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceVariant) {
                                Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.Wifi, null, tint = if (wifiDirectReady) NexoraEmeraldNeon else ext.warning, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (wifiDirectReady) "Wi-Fi Direct" else "No P2P", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }

                        Spacer(Modifier.height(12.dp))
                        Text(statusMessage, style = MaterialTheme.typography.labelLarge, color = NexoraCyan)
                        Spacer(Modifier.height(12.dp))

                        Button(
                            onClick = {
                                if (isScanning) {
                                    onStopNearby()
                                } else {
                                    val needed = PermissionManager.nearbyRuntimePermissions()
                                    val granted = needed.all { PermissionManager.isGranted(context, it) }
                                    if (granted) onStartNearby(localName) else nearbyPermsLauncher.launch(needed)
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isScanning) ext.danger else NexoraEmeraldPrimary
                            ),
                            modifier = Modifier.fillMaxWidth().height(50.dp).testTag("nearby_toggle_btn")
                        ) {
                            Text(if (isScanning) "Stop Discovery" else "Scan Nearby Devices", color = Color.White)
                        }
                    }
                }
            }

            if (peers.isNotEmpty()) {
                item { Text("Nearby Devices", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
                items(peers, key = { it.endpointId }) { peer ->
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Devices, null, tint = NexoraEmeraldNeon)
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(peer.displayName, style = MaterialTheme.typography.titleMedium)
                                    Text(peer.transport, style = MaterialTheme.typography.labelSmall)
                                }
                                when (peer.state) {
                                    PeerConnectionState.DISCOVERED -> {
                                        OutlinedButton(onClick = { onRequestPair(localName, peer) }) {
                                            Text("Pair")
                                        }
                                    }
                                    PeerConnectionState.AWAITING_APPROVAL -> {
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Button(onClick = { onApprovePair(peer.endpointId) }) {
                                                Text("Accept (${peer.authDigits})")
                                            }
                                            OutlinedButton(onClick = { onRejectPair(peer.endpointId) }) {
                                                Text("Reject")
                                            }
                                        }
                                    }
                                    PeerConnectionState.CONNECTED -> {
                                        Text("Connected 🔒", color = NexoraEmeraldNeon, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                            if (peer.state == PeerConnectionState.CONNECTED) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    OutlinedTextField(
                                        value = offlineDraft,
                                        onValueChange = { offlineDraft = it },
                                        placeholder = { Text("Send offline encrypted message…") },
                                        modifier = Modifier.weight(1f),
                                        singleLine = true
                                    )
                                    IconButton(onClick = {
                                        if (offlineDraft.isNotBlank()) {
                                            onSendOfflineText(peer, offlineDraft)
                                            offlineDraft = ""
                                        }
                                    }) {
                                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send Offline", tint = NexoraEmeraldNeon)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (incomingMessages.isNotEmpty()) {
                item { Text("Live Session Messages", style = MaterialTheme.typography.titleMedium) }
                items(incomingMessages) { (sender, msg) ->
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                        Text("$sender: $msg", modifier = Modifier.padding(12.dp))
                    }
                }
            }

            if (transferHistory.isNotEmpty()) {
                item { Text("Offline Transfer Log", style = MaterialTheme.typography.titleMedium) }
                items(transferHistory, key = { it.id }) { item ->
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Row(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                            Text("${item.direction} · ${item.peerName}: ${item.payloadTitle}", modifier = Modifier.weight(1f))
                            Text("${item.sizeBytes} B", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
}
