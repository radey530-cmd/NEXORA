package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.CachedConversationEntity
import com.example.data.model.ConversationFilter
import com.example.ui.components.ContactAvatar
import com.example.ui.components.NexoraTopBar
import com.example.ui.theme.LocalNexoraColors
import com.example.ui.theme.NexoraEmeraldNeon
import com.example.ui.theme.NexoraEmeraldPrimary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ChatsListScreen(
    conversations: List<CachedConversationEntity>,
    activeFilter: ConversationFilter,
    searchQuery: String,
    realtimeConnected: Boolean,
    isGuestLocalMode: Boolean,
    isSoundMuted: Boolean,
    onToggleSoundMute: () -> Unit,
    onFilterChange: (ConversationFilter) -> Unit,
    onSearchChange: (String) -> Unit,
    onOpenConversation: (String, String, String?) -> Unit,
    onOpenAddFriend: () -> Unit,
    onOpenNearbyAir: () -> Unit,
    onOpenTransfers: () -> Unit
) {
    var showSearch by remember { mutableStateOf(false) }
    val ext = LocalNexoraColors.current

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            NexoraTopBar(
                title = "NEXORA",
                subtitle = if (isGuestLocalMode) "Local / Nearby Mode" else if (realtimeConnected) "Realtime Connected · E2EE" else "Offline Cache Ready",
                isSoundMuted = isSoundMuted,
                onToggleSoundMute = onToggleSoundMute,
                actions = {
                    IconButton(onClick = { showSearch = !showSearch }, modifier = Modifier.testTag("chats_search_btn")) {
                        Icon(Icons.Rounded.Search, contentDescription = "Search", tint = Color.White)
                    }
                    IconButton(onClick = onOpenNearbyAir, modifier = Modifier.testTag("chats_nearby_btn")) {
                        Icon(Icons.Rounded.WifiTethering, contentDescription = "NEXORA AIR", tint = NexoraEmeraldNeon)
                    }
                    IconButton(onClick = onOpenAddFriend, modifier = Modifier.testTag("chats_add_friend_btn")) {
                        Icon(Icons.Rounded.PersonAdd, contentDescription = "Add Friend", tint = Color.White)
                    }
                }
            )

            AnimatedVisibility(visible = showSearch) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchChange,
                    placeholder = { Text("Search conversations…") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .testTag("chats_search_input")
                )
            }

            // Segmented Filter Pills matching mockup (All / Groups / Channels)
            Surface(color = ext.headerContainer) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterTabChip(
                        label = stringResource(R.string.tab_all),
                        selected = activeFilter == ConversationFilter.ALL,
                        onClick = { onFilterChange(ConversationFilter.ALL) },
                        modifier = Modifier.weight(1f).testTag("tab_all")
                    )
                    FilterTabChip(
                        label = stringResource(R.string.tab_groups),
                        selected = activeFilter == ConversationFilter.GROUPS,
                        onClick = { onFilterChange(ConversationFilter.GROUPS) },
                        modifier = Modifier.weight(1f).testTag("tab_groups")
                    )
                    FilterTabChip(
                        label = stringResource(R.string.tab_channels),
                        selected = activeFilter == ConversationFilter.CHANNELS,
                        onClick = { onFilterChange(ConversationFilter.CHANNELS) },
                        modifier = Modifier.weight(1f).testTag("tab_channels")
                    )
                }
            }

            // Connection / Mode Banner
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenTransfers)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (realtimeConnected) Icons.Rounded.CloudDone else Icons.Rounded.CloudOff,
                        contentDescription = null,
                        tint = if (realtimeConnected) NexoraEmeraldNeon else ext.warning,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (isGuestLocalMode) {
                            "Local-only mode: Use NEXORA AIR for nearby devices or Sign In for global cloud chat."
                        } else if (realtimeConnected) {
                            "Smart Sync Active · Tap to view Media Transfers"
                        } else {
                            "Room Offline Queue active · Messages auto-sync on reconnect"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (conversations.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(28.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        shape = RoundedCornerShape(22.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                Icons.Rounded.AddComment,
                                contentDescription = null,
                                tint = NexoraEmeraldPrimary,
                                modifier = Modifier.size(48.dp)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "No conversations yet",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Add a friend with an NX-XXXX-XXXX invite code, create a group, or use NEXORA AIR offline.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 96.dp)
                ) {
                    items(conversations, key = { it.id }) { conv ->
                        ConversationRow(
                            conv = conv,
                            onClick = { onOpenConversation(conv.id, conv.title, conv.peerUserId) }
                        )
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                            modifier = Modifier.padding(start = 78.dp, end = 16.dp)
                        )
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = onOpenAddFriend,
            containerColor = NexoraEmeraldPrimary,
            contentColor = Color.White,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(18.dp)
                .testTag("chats_fab_add_friend")
        ) {
            Icon(Icons.Rounded.PersonAdd, contentDescription = stringResource(R.string.add_friend))
        }
    }
}

@Composable
private fun FilterTabChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (selected) NexoraEmeraldPrimary else Color(0x26FFFFFF),
        modifier = modifier
            .height(38.dp)
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = Color.White,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
            )
        }
    }
}

@Composable
private fun ConversationRow(
    conv: CachedConversationEntity,
    onClick: () -> Unit
) {
    val timeText = remember(conv.lastMessageTimeMs) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(conv.lastMessageTimeMs))
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("conv_row_${conv.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ContactAvatar(name = conv.title, isOnline = conv.isOnline, size = 52.dp)
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = conv.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (conv.isEncrypted) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(
                        Icons.Rounded.Lock,
                        contentDescription = "E2EE",
                        tint = NexoraEmeraldNeon,
                        modifier = Modifier.size(14.dp)
                    )
                }
                if (conv.isMuted) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        Icons.Rounded.NotificationsOff,
                        contentDescription = "Muted",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = conv.subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = timeText,
                style = MaterialTheme.typography.labelSmall,
                color = if (conv.unreadCount > 0) NexoraEmeraldNeon else MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (conv.unreadCount > 0) {
                Spacer(modifier = Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(NexoraEmeraldPrimary),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = conv.unreadCount.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
