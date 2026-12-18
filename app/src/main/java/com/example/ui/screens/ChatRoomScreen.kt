package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Poll
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.CachedMessageEntity
import com.example.data.local.VerifiedSafetyNumberEntity
import com.example.ui.components.NexoraTopBar
import com.example.ui.theme.LocalNexoraColors
import com.example.ui.theme.NexoraCyan
import com.example.ui.theme.NexoraEmeraldNeon
import com.example.ui.theme.NexoraEmeraldPrimary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ChatRoomScreen(
    conversationId: String,
    title: String,
    peerUserId: String?,
    messages: List<CachedMessageEntity>,
    isPeerTyping: Boolean,
    safetyNumber: VerifiedSafetyNumberEntity?,
    isSoundMuted: Boolean,
    onToggleSoundMute: () -> Unit,
    onBack: () -> Unit,
    onSendMessage: (String, String?, String?, Int?, Long?) -> Unit,
    onSendPoll: (String, List<String>) -> Unit,
    onEditMessage: (String, String) -> Unit,
    onDeleteMessage: (String, Boolean) -> Unit,
    onTogglePin: (String, Boolean) -> Unit,
    onReact: (String, String, String) -> Unit,
    onTyping: (Boolean) -> Unit,
    onOpenMediaPicker: () -> Unit,
    onStartAudioCall: () -> Unit,
    onStartVideoCall: () -> Unit,
    onLoadSafetyNumber: () -> Unit,
    onVerifySafetyNumber: () -> Unit,
    onLoadOlderMessages: (Long, String?) -> Unit = { _, _ -> }
) {
    val ext = LocalNexoraColors.current
    var draft by remember { mutableStateOf("") }
    var replyTarget by remember { mutableStateOf<CachedMessageEntity?>(null) }
    var editingTarget by remember { mutableStateOf<CachedMessageEntity?>(null) }
    var selectedMessage by remember { mutableStateOf<CachedMessageEntity?>(null) }
    var showSearch by remember { mutableStateOf(false) }
    var searchTerm by remember { mutableStateOf("") }
    var showMenu by remember { mutableStateOf(false) }
    var disappearSeconds by remember { mutableStateOf<Int?>(null) }
    var scheduleMinutes by remember { mutableStateOf<Int?>(null) }
    var showSafetyDialog by remember { mutableStateOf(false) }
    var showPollDialog by remember { mutableStateOf(false) }

    val quickReplies = listOf("تمام 👍", "في الطريق", "أرسل الملف الآن", "On my way")
    val pinned = messages.lastOrNull { it.isPinned && !it.deletedForEveryone }
    val visibleMessages = remember(messages, searchTerm) {
        if (searchTerm.isBlank()) messages
        else messages.filter { it.plaintext.contains(searchTerm, ignoreCase = true) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .navigationBarsPadding()
    ) {
        NexoraTopBar(
            title = title,
            subtitle = if (isPeerTyping) "Typing…" else stringResource(R.string.e2ee_verified),
            onBack = onBack,
            isSoundMuted = isSoundMuted,
            onToggleSoundMute = onToggleSoundMute,
            actions = {
                IconButton(onClick = onStartVideoCall, modifier = Modifier.testTag("chat_video_call_btn")) {
                    Icon(Icons.Rounded.Videocam, contentDescription = "Video Call", tint = Color.White)
                }
                IconButton(onClick = onStartAudioCall, modifier = Modifier.testTag("chat_audio_call_btn")) {
                    Icon(Icons.Rounded.Call, contentDescription = "Voice Call", tint = Color.White)
                }
                Box {
                    IconButton(onClick = { showMenu = true }) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = "More", tint = Color.White)
                    }
                    DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("Search in Chat") },
                            leadingIcon = { Icon(Icons.Rounded.Search, null) },
                            onClick = { showSearch = !showSearch; showMenu = false }
                        )
                        DropdownMenuItem(
                            text = { Text("Verify E2EE Safety Number") },
                            leadingIcon = { Icon(Icons.Rounded.Lock, null) },
                            onClick = {
                                onLoadSafetyNumber()
                                showSafetyDialog = true
                                showMenu = false
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(if (disappearSeconds == null) "Disappearing: 1 Hour" else "Disable Disappearing") },
                            leadingIcon = { Icon(Icons.Rounded.Timer, null) },
                            onClick = {
                                disappearSeconds = if (disappearSeconds == null) 3600 else null
                                showMenu = false
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(if (scheduleMinutes == null) "Schedule (+5 min)" else "Send Immediately") },
                            leadingIcon = { Icon(Icons.Rounded.Schedule, null) },
                            onClick = {
                                scheduleMinutes = if (scheduleMinutes == null) 5 else null
                                showMenu = false
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Create Poll") },
                            leadingIcon = { Icon(Icons.Rounded.Poll, null) },
                            onClick = { showPollDialog = true; showMenu = false }
                        )
                    }
                }
            }
        )

        AnimatedVisibility(visible = showSearch) {
            OutlinedTextField(
                value = searchTerm,
                onValueChange = { searchTerm = it },
                placeholder = { Text("Filter messages…") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }

        if (pinned != null) {
            Surface(color = MaterialTheme.colorScheme.surfaceVariant) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.PushPin, null, tint = NexoraEmeraldNeon, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Pinned: ${pinned.plaintext}",
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        if (disappearSeconds != null || scheduleMinutes != null) {
            Surface(color = Color(0x227A5CFF)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (disappearSeconds != null) {
                        Text("⏱ Disappearing: ${disappearSeconds!! / 60}m", style = MaterialTheme.typography.labelSmall, color = NexoraCyan)
                    }
                    if (scheduleMinutes != null) {
                        Text("📅 Scheduled: +${scheduleMinutes}m", style = MaterialTheme.typography.labelSmall, color = NexoraEmeraldNeon)
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (visibleMessages.isNotEmpty() && searchTerm.isBlank()) {
                item(key = "load_older_header") {
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        TextButton(
                            onClick = {
                                val oldest = visibleMessages.first()
                                onLoadOlderMessages(oldest.createdAtMs, oldest.id)
                            },
                            modifier = Modifier.testTag("chat_load_older_btn")
                        ) {
                            Text("Load earlier messages", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
            items(visibleMessages, key = { it.clientUuid }) { msg ->
                MessageBubble(
                    msg = msg,
                    onLongPress = { selectedMessage = msg }
                )
            }
        }

        // Quick Reply Chips
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            quickReplies.take(3).forEach { chip ->
                Surface(
                    onClick = { draft = chip },
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Text(
                        text = chip,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        }

        // Reply / Edit Bar
        val activeContext = replyTarget ?: editingTarget
        if (activeContext != null) {
            Surface(color = MaterialTheme.colorScheme.surfaceVariant) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (editingTarget != null) Icons.Rounded.Edit else Icons.AutoMirrored.Rounded.Reply,
                        contentDescription = null,
                        tint = NexoraEmeraldNeon,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = activeContext.plaintext,
                        maxLines = 1,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    IconButton(onClick = { replyTarget = null; editingTarget = null }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Cancel")
                    }
                }
            }
        }

        // Composer Row matching mockup
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onOpenMediaPicker, modifier = Modifier.testTag("chat_attach_btn")) {
                Icon(Icons.Rounded.AttachFile, contentDescription = "Attach Media")
            }
            OutlinedTextField(
                value = draft,
                onValueChange = {
                    draft = it
                    onTyping(false)
                },
                placeholder = { Text(stringResource(R.string.type_message)) },
                shape = RoundedCornerShape(24.dp),
                maxLines = 4,
                modifier = Modifier.weight(1f).testTag("chat_message_input")
            )
            Spacer(modifier = Modifier.width(8.dp))
            Surface(
                shape = CircleShape,
                color = NexoraEmeraldPrimary,
                modifier = Modifier.size(48.dp)
            ) {
                IconButton(
                    onClick = {
                        val text = draft.trim()
                        if (editingTarget != null && text.isNotBlank()) {
                            onEditMessage(editingTarget!!.id, text)
                            editingTarget = null
                            draft = ""
                        } else if (text.isNotBlank()) {
                            val schedMs = scheduleMinutes?.let { System.currentTimeMillis() + it * 60_000L }
                            onSendMessage(text, replyTarget?.id, replyTarget?.plaintext?.take(48), disappearSeconds, schedMs)
                            replyTarget = null
                            draft = ""
                        } else {
                            onTyping(true)
                        }
                    },
                    modifier = Modifier.testTag("chat_send_btn")
                ) {
                    Icon(
                        imageVector = if (draft.isNotBlank()) Icons.AutoMirrored.Rounded.Send else Icons.Rounded.Mic,
                        contentDescription = "Send",
                        tint = Color.White
                    )
                }
            }
        }
    }

    // Message Actions Dialog
    selectedMessage?.let { msg ->
        AlertDialog(
            onDismissRequest = { selectedMessage = null },
            title = { Text("Message Options") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("❤️", "👍", "🔥", "😂", "👏").forEach { emoji ->
                            TextButton(onClick = {
                                onReact(msg.id, msg.reactionsSummary, emoji)
                                selectedMessage = null
                            }) {
                                Text(emoji, style = MaterialTheme.typography.titleLarge)
                            }
                        }
                    }
                    TextButton(onClick = { replyTarget = msg; selectedMessage = null }) {
                        Icon(Icons.AutoMirrored.Rounded.Reply, null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.reply))
                    }
                    if (msg.isOutgoing && !msg.deletedForEveryone) {
                        TextButton(onClick = {
                            editingTarget = msg
                            draft = msg.plaintext
                            selectedMessage = null
                        }) {
                            Icon(Icons.Rounded.Edit, null)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.edit))
                        }
                    }
                    TextButton(onClick = {
                        onTogglePin(msg.id, !msg.isPinned)
                        selectedMessage = null
                    }) {
                        Icon(Icons.Rounded.PushPin, null)
                        Spacer(Modifier.width(8.dp))
                        Text(if (msg.isPinned) "Unpin" else stringResource(R.string.pin_message))
                    }
                    TextButton(onClick = { onDeleteMessage(msg.id, false); selectedMessage = null }) {
                        Icon(Icons.Rounded.Delete, null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.delete_for_me))
                    }
                    if (msg.isOutgoing) {
                        TextButton(onClick = { onDeleteMessage(msg.id, true); selectedMessage = null }) {
                            Icon(Icons.Rounded.Delete, null, tint = ext.danger)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.delete_for_everyone), color = ext.danger)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { selectedMessage = null }) { Text("Close") }
            }
        )
    }

    if (showSafetyDialog) {
        AlertDialog(
            onDismissRequest = { showSafetyDialog = false },
            title = { Text("E2EE Safety Number") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = safetyNumber?.safetyNumber ?: if (peerUserId == null) "Group/Channel E2EE key active." else "Loading peer key bundle…",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (safetyNumber?.isVerified == true) "✅ Verified with peer" else "Compare these 60 digits with your friend to verify end-to-end encryption.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            },
            confirmButton = {
                if (peerUserId != null && safetyNumber != null) {
                    TextButton(onClick = { onVerifySafetyNumber(); showSafetyDialog = false }) {
                        Text("Mark Verified")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showSafetyDialog = false }) { Text("Close") }
            }
        )
    }

    if (showPollDialog) {
        var q by remember { mutableStateOf("") }
        var opt1 by remember { mutableStateOf("") }
        var opt2 by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPollDialog = false },
            title = { Text("Create Encrypted Poll") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = q, onValueChange = { q = it }, label = { Text("Question") })
                    OutlinedTextField(value = opt1, onValueChange = { opt1 = it }, label = { Text("Option 1") })
                    OutlinedTextField(value = opt2, onValueChange = { opt2 = it }, label = { Text("Option 2") })
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onSendPoll(q, listOf(opt1, opt2).filter { it.isNotBlank() })
                    showPollDialog = false
                }) { Text("Send Poll") }
            },
            dismissButton = {
                TextButton(onClick = { showPollDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(
    msg: CachedMessageEntity,
    onLongPress: () -> Unit
) {
    val ext = LocalNexoraColors.current
    val timeStr = remember(msg.createdAtMs) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(msg.createdAtMs))
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (msg.isOutgoing) Alignment.End else Alignment.Start
    ) {
        Surface(
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (msg.isOutgoing) 18.dp else 4.dp,
                bottomEnd = if (msg.isOutgoing) 4.dp else 18.dp
            ),
            color = if (msg.isOutgoing) ext.outgoingBubble else ext.incomingBubble,
            modifier = Modifier
                .widthIn(max = 310.dp)
                .clip(RoundedCornerShape(18.dp))
                .combinedClickable(onClick = {}, onLongClick = onLongPress)
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                if (!msg.replyPreview.isNullOrBlank()) {
                    Surface(
                        color = Color(0x22000000),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)
                    ) {
                        Text(
                            text = msg.replyPreview,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(6.dp),
                            maxLines = 1
                        )
                    }
                }
                if (msg.deletedForEveryone) {
                    Text(
                        text = "This message was deleted",
                        fontStyle = FontStyle.Italic,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium
                    )
                } else {
                    Text(
                        text = msg.plaintext,
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (msg.isOutgoing) ext.outgoingText else ext.incomingText
                    )
                }
                if (msg.reactionsSummary.isNotBlank()) {
                    Text(text = msg.reactionsSummary, style = MaterialTheme.typography.labelLarge)
                }
                Spacer(modifier = Modifier.height(3.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (msg.isEdited) {
                        Text("edited", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(timeStr, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (msg.isOutgoing) {
                        val (statusIcon, statusTint) = when (msg.deliveryStatus) {
                            "READ" -> Icons.Rounded.DoneAll to NexoraCyan
                            "DELIVERED" -> Icons.Rounded.DoneAll to NexoraEmeraldNeon
                            "SENT" -> Icons.Rounded.Done to NexoraEmeraldNeon
                            "SENDING" -> Icons.Rounded.Sync to NexoraCyan
                            "FAILED" -> Icons.Rounded.ErrorOutline to ext.danger
                            else -> Icons.Rounded.Schedule to MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Icon(
                            imageVector = statusIcon,
                            contentDescription = msg.deliveryStatus,
                            tint = statusTint,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }
    }
}
