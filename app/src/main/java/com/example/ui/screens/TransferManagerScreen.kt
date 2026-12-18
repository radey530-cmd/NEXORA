package com.example.ui.screens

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.MediaTransferEntity
import com.example.ui.components.NexoraTopBar
import com.example.ui.theme.LocalNexoraColors
import com.example.ui.theme.NexoraEmeraldNeon
import com.example.ui.theme.NexoraEmeraldPrimary

@Composable
fun TransferManagerScreen(
    transfers: List<MediaTransferEntity>,
    isSoundMuted: Boolean,
    onToggleSoundMute: () -> Unit,
    onBack: () -> Unit,
    onCancelTransfer: (String) -> Unit,
    onRemoveTransfer: (String) -> Unit
) {
    val ext = LocalNexoraColors.current

    Column(modifier = Modifier.fillMaxSize()) {
        NexoraTopBar(
            title = stringResource(R.string.transfer_in_progress),
            subtitle = "E2EE Resumable & SHA-256 Verified Transfers",
            onBack = onBack,
            isSoundMuted = isSoundMuted,
            onToggleSoundMute = onToggleSoundMute
        )

        if (transfers.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(modifier = Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Rounded.CloudUpload, null, tint = NexoraEmeraldPrimary, modifier = Modifier.size(48.dp))
                        Spacer(Modifier.height(10.dp))
                        Text("No active media transfers", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Photos, videos, voice notes, and encrypted files sent in chats appear here with live progress.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(transfers, key = { it.id }) { item ->
                    val progress = if (item.totalBytes > 0) {
                        (item.transferredBytes.toFloat() / item.totalBytes.toFloat()).coerceIn(0f, 1f)
                    } else 0f
                    val pct = (progress * 100).toInt()
                    val sentMb = String.format("%.2f", item.transferredBytes / (1024f * 1024f))
                    val totalMb = String.format("%.2f", item.totalBytes / (1024f * 1024f))

                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(item.fileName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text("$pct%", color = NexoraEmeraldNeon, fontWeight = FontWeight.Bold)
                            }
                            LinearProgressIndicator(
                                progress = { progress },
                                color = NexoraEmeraldPrimary,
                                modifier = Modifier.fillMaxWidth().height(8.dp)
                            )
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("$sentMb MB / $totalMb MB", style = MaterialTheme.typography.bodyMedium)
                                Text(item.status, style = MaterialTheme.typography.labelLarge, color = if (item.status == "FAILED") ext.danger else NexoraEmeraldNeon)
                            }
                            if (item.sha256Hash.isNotBlank()) {
                                Text("SHA-256: ${item.sha256Hash.take(24)}…", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (!item.errorMessage.isNullOrBlank()) {
                                Text(item.errorMessage, style = MaterialTheme.typography.labelSmall, color = ext.danger)
                            }
                            if (item.status == "ACTIVE" || item.status == "QUEUED") {
                                Button(
                                    onClick = { onCancelTransfer(item.id) },
                                    colors = ButtonDefaults.buttonColors(containerColor = NexoraEmeraldPrimary),
                                    modifier = Modifier.fillMaxWidth().testTag("cancel_transfer_${item.id}")
                                ) {
                                    Text(stringResource(R.string.cancel), color = Color.White)
                                }
                            } else {
                                OutlinedButton(
                                    onClick = { onRemoveTransfer(item.id) },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Clear Record")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
