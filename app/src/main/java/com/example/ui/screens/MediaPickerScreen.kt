package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.ui.components.NexoraTopBar
import com.example.ui.theme.LocalNexoraColors
import com.example.ui.theme.NexoraEmeraldNeon
import com.example.ui.theme.NexoraEmeraldPrimary

private enum class MediaPickTab { PHOTOS, VIDEOS, FILES }

@Composable
fun MediaPickerScreen(
    conversationId: String,
    isSoundMuted: Boolean,
    onToggleSoundMute: () -> Unit,
    onBack: () -> Unit,
    onSendSelected: (List<Uri>, String) -> Unit
) {
    val ext = LocalNexoraColors.current
    var activeTab by remember { mutableStateOf(MediaPickTab.PHOTOS) }
    var selectedUris by remember { mutableStateOf<List<Uri>>(emptyList()) }

    val multiPhotoLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 10)
    ) { uris ->
        if (uris.isNotEmpty()) selectedUris = (selectedUris + uris).distinct()
    }

    val documentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) selectedUris = (selectedUris + uris).distinct()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
    ) {
        NexoraTopBar(
            title = stringResource(R.string.send_file),
            subtitle = "Zero-permission Photo Picker & SAF · E2EE per-file key",
            onBack = onBack,
            isSoundMuted = isSoundMuted,
            onToggleSoundMute = onToggleSoundMute
        )

        // Tabs matching mockup
        Surface(color = ext.headerContainer) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MediaTabButton(Icons.Rounded.PhotoLibrary, stringResource(R.string.photos), activeTab == MediaPickTab.PHOTOS, Modifier.weight(1f)) {
                    activeTab = MediaPickTab.PHOTOS
                }
                MediaTabButton(Icons.Rounded.VideoLibrary, stringResource(R.string.videos), activeTab == MediaPickTab.VIDEOS, Modifier.weight(1f)) {
                    activeTab = MediaPickTab.VIDEOS
                }
                MediaTabButton(Icons.Rounded.Description, stringResource(R.string.files), activeTab == MediaPickTab.FILES, Modifier.weight(1f)) {
                    activeTab = MediaPickTab.FILES
                }
            }
        }

        Column(
            modifier = Modifier.weight(1f).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedButton(
                onClick = {
                    when (activeTab) {
                        MediaPickTab.PHOTOS -> multiPhotoLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        MediaPickTab.VIDEOS -> multiPhotoLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                        MediaPickTab.FILES -> documentLauncher.launch(
                            arrayOf(
                                "application/pdf",
                                "application/zip",
                                "audio/*",
                                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                            )
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth().height(52.dp).testTag("media_pick_system_btn"),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Rounded.FolderOpen, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(
                    when (activeTab) {
                        MediaPickTab.PHOTOS -> "Choose Photos from System Picker"
                        MediaPickTab.VIDEOS -> "Choose Videos from System Picker"
                        MediaPickTab.FILES -> "Choose PDF / Audio / Docs / ZIP"
                    }
                )
            }

            if (selectedUris.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(modifier = Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Rounded.AudioFile, null, tint = NexoraEmeraldPrimary, modifier = Modifier.size(44.dp))
                            Spacer(Modifier.height(10.dp))
                            Text("No files selected", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Every file is compressed adaptively, encrypted with a unique 256-bit key, and SHA-256 verified before upload.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(104.dp),
                    contentPadding = PaddingValues(4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(selectedUris, key = { it.toString() }) { uri ->
                        Box(
                            modifier = Modifier
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .clickable { selectedUris = selectedUris - uri }
                        ) {
                            AsyncImage(
                                model = uri,
                                contentDescription = "Selected media",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = "Selected",
                                tint = NexoraEmeraldNeon,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(6.dp)
                                    .size(22.dp)
                                    .background(Color(0x990A1220), CircleShape)
                            )
                        }
                    }
                }
            }
        }

        Surface(shadowElevation = 6.dp, color = MaterialTheme.colorScheme.surface) {
            Button(
                onClick = {
                    val msgType = when (activeTab) {
                        MediaPickTab.PHOTOS -> "image"
                        MediaPickTab.VIDEOS -> "video"
                        MediaPickTab.FILES -> "file"
                    }
                    onSendSelected(selectedUris, msgType)
                },
                enabled = selectedUris.isNotEmpty() && conversationId.isNotBlank(),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
                    .height(52.dp)
                    .testTag("media_send_btn"),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = NexoraEmeraldPrimary)
            ) {
                Text("إرسال / Send (${selectedUris.size})", color = Color.White)
            }
        }
    }
}

@Composable
private fun MediaTabButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) NexoraEmeraldPrimary else Color(0x24FFFFFF),
        modifier = modifier.height(44.dp).clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(label, color = Color.White, style = MaterialTheme.typography.labelLarge)
        }
    }
}
