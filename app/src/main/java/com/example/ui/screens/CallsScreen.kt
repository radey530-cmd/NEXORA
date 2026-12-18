package com.example.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.calls.ActiveCallUiState
import com.example.calls.CallPhase
import com.example.data.local.CallHistoryEntity
import com.example.data.model.UserProfile
import com.example.permissions.PermissionManager
import com.example.ui.components.ContactAvatar
import com.example.ui.components.NexoraTopBar
import com.example.ui.theme.NexoraDanger
import com.example.ui.theme.NexoraDeepNavy
import com.example.ui.theme.NexoraEmeraldNeon
import com.example.ui.theme.NexoraEmeraldPrimary

@Composable
fun CallsScreen(
    activeCall: ActiveCallUiState,
    callHistory: List<CallHistoryEntity>,
    friends: List<UserProfile>,
    isSoundMuted: Boolean,
    onToggleSoundMute: () -> Unit,
    onStartCall: (String, String, Boolean) -> Unit,
    onAcceptCall: () -> Unit,
    onHangUp: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onToggleCamera: () -> Unit,
    onResetCall: () -> Unit
) {
    val context = LocalContext.current
    var pendingCallTarget by remember { mutableStateOf<Triple<String, String, Boolean>?>(null) }

    val callPermsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val micGranted = grants[Manifest.permission.RECORD_AUDIO] == true
        val target = pendingCallTarget
        pendingCallTarget = null
        if (micGranted && target != null) {
            onStartCall(target.first, target.second, target.third)
        }
    }

    fun launchWithJitPerms(peerId: String, peerName: String, isVideo: Boolean) {
        val needed = if (isVideo) {
            arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
        } else {
            arrayOf(Manifest.permission.RECORD_AUDIO)
        }
        val allGranted = needed.all { PermissionManager.isGranted(context, it) }
        if (allGranted) {
            onStartCall(peerId, peerName, isVideo)
        } else {
            pendingCallTarget = Triple(peerId, peerName, isVideo)
            callPermsLauncher.launch(needed)
        }
    }

    if (activeCall.phase != CallPhase.IDLE) {
        // Active Call UI matching mockup
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color(0xFF0A2D1F), NexoraDeepNavy)))
                .padding(24.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = 42.dp)) {
                    Text(
                        text = when (activeCall.phase) {
                            CallPhase.CONNECTING_STUN -> stringResource(R.string.call_connecting)
                            CallPhase.RINGING_OUTGOING, CallPhase.RINGING_INCOMING -> stringResource(R.string.call_ringing)
                            CallPhase.ACTIVE -> stringResource(R.string.call_in_progress)
                            else -> activeCall.statusDetail
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = NexoraEmeraldNeon
                    )
                    Spacer(modifier = Modifier.height(28.dp))
                    ContactAvatar(name = activeCall.peerName.ifBlank { "NEXORA" }, isOnline = true, size = 112.dp)
                    Spacer(modifier = Modifier.height(20.dp))
                    Text(
                        text = activeCall.peerName,
                        style = MaterialTheme.typography.headlineMedium,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    val mm = (activeCall.durationSec / 60).toString().padStart(2, '0')
                    val ss = (activeCall.durationSec % 60).toString().padStart(2, '0')
                    Text(
                        text = "$mm:$ss",
                        style = MaterialTheme.typography.titleLarge,
                        color = Color(0xFFD0E4DC)
                    )
                    if (!activeCall.statusDetail.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = activeCall.statusDetail,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF9FB0C7)
                        )
                    }
                    if (!activeCall.turnConfigured) {
                        Text(
                            text = "STUN-only (set TURN_SERVER_URL in Secrets for symmetric NAT relay)",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFFFB020)
                        )
                    }
                }

                // Bottom Call Controls matching mockup
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(bottom = 28.dp)) {
                    if (activeCall.phase == CallPhase.RINGING_INCOMING) {
                        Button(
                            onClick = onAcceptCall,
                            colors = ButtonDefaults.buttonColors(containerColor = NexoraEmeraldPrimary),
                            modifier = Modifier.fillMaxWidth().height(54.dp)
                        ) {
                            Text("Answer Call", color = Color.White)
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(22.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CallControlCircle(
                            icon = if (activeCall.isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                            label = stringResource(R.string.mute_mic),
                            active = activeCall.isMuted,
                            onClick = onToggleMute
                        )
                        CallControlCircle(
                            icon = Icons.AutoMirrored.Rounded.VolumeUp,
                            label = stringResource(R.string.speaker),
                            active = activeCall.isSpeakerOn,
                            onClick = onToggleSpeaker
                        )
                        CallControlCircle(
                            icon = if (activeCall.isCameraOn) Icons.Rounded.Videocam else Icons.Rounded.VideocamOff,
                            label = stringResource(R.string.toggle_video),
                            active = activeCall.isCameraOn && activeCall.isVideo,
                            onClick = onToggleCamera
                        )
                    }

                    Spacer(modifier = Modifier.height(26.dp))

                    Surface(
                        shape = CircleShape,
                        color = NexoraDanger,
                        modifier = Modifier.size(66.dp)
                    ) {
                        IconButton(
                            onClick = {
                                if (activeCall.phase == CallPhase.ENDED || activeCall.phase == CallPhase.FAILED) {
                                    onResetCall()
                                } else {
                                    onHangUp()
                                }
                            },
                            modifier = Modifier.testTag("call_hangup_btn")
                        ) {
                            Icon(Icons.Rounded.CallEnd, contentDescription = stringResource(R.string.end_call), tint = Color.White, modifier = Modifier.size(30.dp))
                        }
                    }
                }
            }
        }
        return
    }

    Column(modifier = Modifier.fillMaxSize()) {
        NexoraTopBar(
            title = stringResource(R.string.nav_calls),
            subtitle = "WebRTC · STUN/TURN Signaling",
            isSoundMuted = isSoundMuted,
            onToggleSoundMute = onToggleSoundMute
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (friends.isNotEmpty()) {
                item { Text("Start Encrypted Call", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
                items(friends, key = { it.id }) { friend ->
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ContactAvatar(name = friend.fullName, isOnline = friend.isOnline, size = 44.dp)
                            Spacer(Modifier.width(12.dp))
                            Text(friend.fullName, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            IconButton(onClick = { launchWithJitPerms(friend.id, friend.fullName, false) }) {
                                Icon(Icons.Rounded.Call, contentDescription = "Audio Call", tint = NexoraEmeraldNeon)
                            }
                            IconButton(onClick = { launchWithJitPerms(friend.id, friend.fullName, true) }) {
                                Icon(Icons.Rounded.Videocam, contentDescription = "Video Call", tint = NexoraEmeraldNeon)
                            }
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.height(6.dp))
                Text("Call History", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }

            if (callHistory.isEmpty()) {
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Text(
                            text = "No calls yet. Add a friend to place real STUN/ICE WebRTC calls.",
                            modifier = Modifier.padding(16.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                items(callHistory, key = { it.id }) { item ->
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                if (item.callType == "video") Icons.Rounded.Videocam else Icons.Rounded.Call,
                                contentDescription = null,
                                tint = NexoraEmeraldPrimary
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.peerName, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "${item.direction} · ${item.status} · ${item.durationSec}s",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CallControlCircle(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            shape = CircleShape,
            color = if (active) Color.White else Color(0x33FFFFFF),
            modifier = Modifier.size(56.dp)
        ) {
            IconButton(onClick = onClick) {
                Icon(icon, contentDescription = label, tint = if (active) NexoraDeepNavy else Color.White)
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = Color.White)
    }
}
