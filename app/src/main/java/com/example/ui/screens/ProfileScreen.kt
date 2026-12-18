package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.UserDeviceDto
import com.example.data.model.UserProfile
import com.example.ui.components.ContactAvatar
import com.example.ui.components.NexoraTopBar
import com.example.ui.theme.LocalNexoraColors
import com.example.ui.theme.NexoraEmeraldNeon
import com.example.ui.theme.NexoraEmeraldPrimary

@Composable
fun ProfileScreen(
    profile: UserProfile?,
    inviteCode: String?,
    devices: List<UserDeviceDto>,
    isGuestLocalMode: Boolean,
    isSoundMuted: Boolean,
    onToggleSoundMute: () -> Unit,
    onUpdateProfile: (String, String, String, String) -> Unit,
    onRevokeDevice: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenNetGuardShizuku: () -> Unit,
    onSignOut: () -> Unit
) {
    val ext = LocalNexoraColors.current
    var showEditDialog by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        NexoraTopBar(
            title = stringResource(R.string.profile),
            isSoundMuted = isSoundMuted,
            onToggleSoundMute = onToggleSoundMute,
            actions = {
                if (profile != null) {
                    IconButton(onClick = { showEditDialog = true }, modifier = Modifier.testTag("profile_edit_btn")) {
                        Icon(Icons.Rounded.Edit, contentDescription = "Edit Profile", tint = Color.White)
                    }
                }
            }
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 96.dp)
        ) {
            // Hero Header Card matching mockup
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ext.headerContainer)
                        .padding(vertical = 22.dp, horizontal = 20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        ContactAvatar(
                            name = profile?.fullName ?: if (isGuestLocalMode) "Local User" else "NEXORA",
                            isOnline = profile?.isOnline == true,
                            size = 86.dp
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = profile?.fullName ?: if (isGuestLocalMode) "Local / Nearby User" else "Sign in to sync profile",
                            style = MaterialTheme.typography.headlineMedium,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = inviteCode ?: "@${profile?.username ?: "local"}",
                            style = MaterialTheme.typography.labelLarge,
                            color = NexoraEmeraldNeon
                        )
                        val bioText = profile?.bio?.takeIf { it.isNotBlank() }
                        if (bioText != null) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = bioText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color(0xFFD2E4DC)
                            )
                        }
                    }
                }
            }

            // Menu List matching mockup
            item {
                Spacer(modifier = Modifier.height(10.dp))
                ProfileMenuRow(Icons.Rounded.Person, stringResource(R.string.profile), profile?.username ?: "Edit bio & details") {
                    if (profile != null) showEditDialog = true
                }
                ProfileMenuRow(Icons.Rounded.Lock, stringResource(R.string.privacy_security), "E2EE · Safety Numbers · Visibility", onClick = onOpenSettings)
                ProfileMenuRow(Icons.Rounded.Notifications, stringResource(R.string.notifications), "Channels · Smart DND · Quick Tile", onClick = onOpenSettings)
                ProfileMenuRow(Icons.Rounded.Settings, stringResource(R.string.settings), "Theme · Language · Storage · Permissions", onClick = onOpenSettings)
                ProfileMenuRow(Icons.Rounded.Devices, "Net Guard & Shizuku", "DoH DNS · VpnService · Proof Console", onClick = onOpenNetGuardShizuku)
                ProfileMenuRow(Icons.Rounded.Info, stringResource(R.string.about_app), "NEXORA v1.0.0 · Free Tier Limits & Architecture") {
                    showAboutDialog = true
                }
            }

            if (devices.isNotEmpty()) {
                item {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Active Devices (${devices.size})",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                }
                items(devices, key = { it.id }) { dev ->
                    Card(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Devices, null, tint = NexoraEmeraldPrimary)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(dev.deviceName, style = MaterialTheme.typography.titleMedium)
                                Text(if (dev.isRevoked) "Revoked" else "Active (${dev.platform})", style = MaterialTheme.typography.labelSmall)
                            }
                            if (!dev.isRevoked) {
                                TextButton(onClick = { onRevokeDevice(dev.id) }) {
                                    Text("Revoke", color = ext.danger)
                                }
                            }
                        }
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(14.dp))
                ProfileMenuRow(
                    icon = Icons.AutoMirrored.Rounded.Logout,
                    title = if (isGuestLocalMode) "Exit Local Mode / Sign In" else "Sign Out",
                    subtitle = "Securely clears local session tokens",
                    tint = ext.danger,
                    onClick = onSignOut
                )
            }
        }
    }

    if (showEditDialog && profile != null) {
        var name by remember { mutableStateOf(profile.fullName) }
        var bio by remember { mutableStateOf(profile.bio) }
        AlertDialog(
            onDismissRequest = { showEditDialog = false },
            title = { Text("Edit Profile") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Full Name") })
                    OutlinedTextField(value = bio, onValueChange = { bio = it }, label = { Text("Bio") })
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onUpdateProfile(name, bio, profile.presenceVisibility, profile.avatarVisibility)
                    showEditDialog = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showEditDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showAboutDialog) {
        AlertDialog(
            onDismissRequest = { showAboutDialog = false },
            title = { Text("About NEXORA") },
            text = {
                Text(
                    "NEXORA Next-Generation Messenger\n" +
                        "• E2EE: X25519 + Ed25519 + HKDF-SHA256 + AES-256-GCM (Google Tink)\n" +
                        "• Cloud: Supabase Auth, PostgreSQL RLS, Realtime, Storage & Edge Functions\n" +
                        "• Offline: Nearby Connections + BLE/Wi-Fi Direct (physical range only)\n" +
                        "• Calls: STUN/TURN + Supabase Signaling\n" +
                        "• Free Plan Notice: Supabase free tier includes 500MB DB, 1GB Storage & 500K Edge invocations; TURN relay for symmetric NATs requires an external TURN server."
                )
            },
            confirmButton = { TextButton(onClick = { showAboutDialog = false }) { Text("OK") } }
        )
    }
}

@Composable
private fun ProfileMenuRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tint: Color = NexoraEmeraldPrimary,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f), modifier = Modifier.padding(horizontal = 18.dp))
}
