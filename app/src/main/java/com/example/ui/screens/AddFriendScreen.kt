package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.FriendRequestDto
import com.example.data.model.UserProfile
import com.example.ui.components.ContactAvatar
import com.example.ui.components.NexoraQrCard
import com.example.ui.components.NexoraTopBar
import com.example.ui.theme.LocalNexoraColors
import com.example.ui.theme.NexoraEmeraldNeon
import com.example.ui.theme.NexoraEmeraldPrimary

@Composable
fun AddFriendScreen(
    myInviteCode: String?,
    searchedProfile: UserProfile?,
    incomingRequests: List<FriendRequestDto>,
    outgoingRequests: List<FriendRequestDto>,
    friends: List<UserProfile>,
    feedbackMessage: String?,
    isSoundMuted: Boolean,
    onToggleSoundMute: () -> Unit,
    onBack: () -> Unit,
    onLookupCode: (String) -> Unit,
    onSendRequest: (String) -> Unit,
    onRegenerateCode: () -> Unit,
    onRespondRequest: (String, Boolean) -> Unit,
    onCancelOutgoing: (String) -> Unit,
    onRemoveFriend: (String) -> Unit,
    onBlockUser: (String) -> Unit,
    onReportUser: (String, String, String) -> Unit
) {
    val context = LocalContext.current
    val ext = LocalNexoraColors.current
    var codeInput by remember { mutableStateOf("") }
    val displayCode = myInviteCode ?: "NX-SIGN-IN00"

    Column(modifier = Modifier.fillMaxSize()) {
        NexoraTopBar(
            title = stringResource(R.string.add_friend),
            onBack = onBack,
            isSoundMuted = isSoundMuted,
            onToggleSoundMute = onToggleSoundMute
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // QR & Personal Invite Code Card matching mockup
            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        NexoraQrCard(payload = "nexora://invite/$displayCode", size = 176.dp)
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = stringResource(R.string.your_invite_code),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = displayCode,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = NexoraEmeraldNeon,
                                    modifier = Modifier.testTag("my_invite_code_text")
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                IconButton(
                                    onClick = {
                                        val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cb.setPrimaryClip(ClipData.newPlainText("NEXORA Code", displayCode))
                                    },
                                    modifier = Modifier.testTag("copy_invite_code_btn")
                                ) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = stringResource(R.string.copy_code))
                                }
                                IconButton(
                                    onClick = {
                                        val share = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_TEXT, "Add me on NEXORA with invite code: $displayCode")
                                        }
                                        context.startActivity(Intent.createChooser(share, "Share Invite Code"))
                                    }
                                ) {
                                    Icon(Icons.Rounded.Share, contentDescription = stringResource(R.string.share_code))
                                }
                            }
                        }
                        TextButton(onClick = onRegenerateCode) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.regenerate_code))
                        }
                    }
                }
            }

            // Search by friend's code
            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        OutlinedTextField(
                            value = codeInput,
                            onValueChange = { codeInput = it.uppercase() },
                            label = { Text(stringResource(R.string.enter_friend_code)) },
                            leadingIcon = { Icon(Icons.Rounded.Person, null) },
                            trailingIcon = {
                                IconButton(onClick = { onLookupCode(codeInput) }) {
                                    Icon(Icons.Rounded.Search, contentDescription = "Lookup code")
                                }
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("friend_code_input")
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = { onSendRequest(codeInput) },
                            enabled = codeInput.isNotBlank(),
                            modifier = Modifier.fillMaxWidth().height(50.dp).testTag("send_friend_request_btn"),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = NexoraEmeraldPrimary)
                        ) {
                            Text(stringResource(R.string.send_friend_request), color = Color.White)
                        }

                        if (!feedbackMessage.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = feedbackMessage,
                                style = MaterialTheme.typography.bodyMedium,
                                color = NexoraEmeraldNeon
                            )
                        }

                        searchedProfile?.let { prof ->
                            Spacer(modifier = Modifier.height(12.dp))
                            HorizontalDivider()
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                ContactAvatar(name = prof.fullName, isOnline = prof.isOnline)
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(prof.fullName, style = MaterialTheme.typography.titleMedium)
                                    Text("@${prof.username}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                OutlinedButton(onClick = { onSendRequest(codeInput) }) {
                                    Text("Add")
                                }
                            }
                        }
                    }
                }
            }

            if (incomingRequests.isNotEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.friend_requests),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                items(incomingRequests, key = { it.id }) { req ->
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val name = req.senderProfile?.fullName ?: req.senderId.take(8)
                            ContactAvatar(name = name, size = 44.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(name, style = MaterialTheme.typography.titleMedium)
                                Text(req.inviteCodeUsed ?: "Invite code", style = MaterialTheme.typography.labelSmall)
                            }
                            IconButton(onClick = { onRespondRequest(req.id, true) }) {
                                Icon(Icons.Rounded.Check, contentDescription = stringResource(R.string.accept), tint = NexoraEmeraldNeon)
                            }
                            IconButton(onClick = { onRespondRequest(req.id, false) }) {
                                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.decline), tint = ext.danger)
                            }
                        }
                    }
                }
            }

            if (outgoingRequests.isNotEmpty()) {
                item {
                    Text("Pending Sent Requests", style = MaterialTheme.typography.titleMedium)
                }
                items(outgoingRequests, key = { it.id }) { req ->
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = req.receiverProfile?.fullName ?: req.inviteCodeUsed ?: req.receiverId,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { onCancelOutgoing(req.id) }) {
                                Text(stringResource(R.string.cancel))
                            }
                        }
                    }
                }
            }

            if (friends.isNotEmpty()) {
                item {
                    Text("Friends (${friends.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                items(friends, key = { it.id }) { friend ->
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ContactAvatar(name = friend.fullName, isOnline = friend.isOnline, size = 44.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(friend.fullName, style = MaterialTheme.typography.titleMedium)
                                Text("@${friend.username}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { onReportUser(friend.id, "spam", "Reported from friend list") }) {
                                Icon(Icons.Rounded.Flag, contentDescription = stringResource(R.string.report))
                            }
                            IconButton(onClick = { onBlockUser(friend.id) }) {
                                Icon(Icons.Rounded.Block, contentDescription = stringResource(R.string.block), tint = ext.danger)
                            }
                            TextButton(onClick = { onRemoveFriend(friend.id) }) {
                                Text("Remove")
                            }
                        }
                    }
                }
            }
        }
    }
}
