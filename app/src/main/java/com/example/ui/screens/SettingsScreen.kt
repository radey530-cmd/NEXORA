package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.example.data.local.UserPreferences
import com.example.permissions.PermissionManager
import com.example.ui.components.NexoraTopBar
import com.example.ui.theme.LocalNexoraColors
import com.example.ui.theme.NexoraEmeraldNeon
import com.example.ui.theme.NexoraEmeraldPrimary
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    preferences: UserPreferences,
    isSoundMuted: Boolean,
    onToggleSoundMute: () -> Unit,
    onBack: () -> Unit,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetLanguage: (String) -> Unit,
    onSetDataSaver: (Boolean) -> Unit,
    onSetReadReceipts: (Boolean) -> Unit,
    onSetSmartDnd: (Boolean) -> Unit,
    onExportBackup: suspend (String) -> Result<ByteArray>,
    onOpenNetGuardShizuku: () -> Unit
) {
    val context = LocalContext.current
    val ext = LocalNexoraColors.current
    val scope = rememberCoroutineScope()
    var permMatrix by remember { mutableStateOf(PermissionManager.buildMatrix(context)) }
    var showBackupDialog by remember { mutableStateOf(false) }
    var backupPassphrase by remember { mutableStateOf("") }
    var backupStatus by remember { mutableStateOf<String?>(null) }
    var pendingBackupBytes by remember { mutableStateOf<ByteArray?>(null) }

    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        permMatrix = PermissionManager.buildMatrix(context)
    }

    val createBackupDocLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val bytes = pendingBackupBytes
        pendingBackupBytes = null
        if (uri != null && bytes != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
            }.onSuccess {
                backupStatus = "Encrypted backup saved (${bytes.size} bytes)"
            }.onFailure {
                backupStatus = "Export failed: ${it.message}"
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        NexoraTopBar(
            title = stringResource(R.string.settings),
            onBack = onBack,
            isSoundMuted = isSoundMuted,
            onToggleSoundMute = onToggleSoundMute
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Theme Mode selector
            item {
                Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.DarkMode, null, tint = NexoraEmeraldPrimary)
                            Spacer(Modifier.width(10.dp))
                            Text(stringResource(R.string.appearance), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ThemeMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = preferences.themeMode == mode,
                                    onClick = { onSetThemeMode(mode) },
                                    label = { Text(mode.name) },
                                    modifier = Modifier.testTag("theme_chip_${mode.name}")
                                )
                            }
                        }
                    }
                }
            }

            // Language RTL/LTR selector
            item {
                Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Language, null, tint = NexoraEmeraldPrimary)
                            Spacer(Modifier.width(10.dp))
                            Text(stringResource(R.string.language), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            FilterChip(
                                selected = preferences.languageCode == "ar",
                                onClick = { onSetLanguage("ar") },
                                label = { Text("العربية (RTL)") },
                                modifier = Modifier.testTag("lang_chip_ar")
                            )
                            FilterChip(
                                selected = preferences.languageCode == "en",
                                onClick = { onSetLanguage("en") },
                                label = { Text("English (LTR)") },
                                modifier = Modifier.testTag("lang_chip_en")
                            )
                        }
                    }
                }
            }

            // Privacy, Data Saver, Smart DND
            item {
                Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Privacy, Data & DND", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        SettingSwitchRow("Read Receipts", "Show double-blue checkmarks when read", preferences.readReceiptsEnabled, onSetReadReceipts)
                        SettingSwitchRow("Data Saver Mode", "Stronger adaptive image compression", preferences.dataSaverEnabled, onSetDataSaver)
                        SettingSwitchRow("Smart Do Not Disturb", "Links to OS DND policy when granted", preferences.smartDndEnabled, onSetSmartDnd)
                    }
                }
            }

            // Encrypted Local Backup + Net Guard / Shizuku
            item {
                Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(stringResource(R.string.storage_data), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        OutlinedButton(
                            onClick = { showBackupDialog = true },
                            modifier = Modifier.fillMaxWidth().testTag("export_backup_btn")
                        ) {
                            Icon(Icons.Rounded.Backup, null)
                            Spacer(Modifier.width(8.dp))
                            Text("Export Encrypted Local Backup (.nxbk)")
                        }
                        if (!backupStatus.isNullOrBlank()) {
                            Text(backupStatus!!, style = MaterialTheme.typography.bodyMedium, color = NexoraEmeraldNeon)
                        }
                        Button(
                            onClick = onOpenNetGuardShizuku,
                            colors = ButtonDefaults.buttonColors(containerColor = NexoraEmeraldPrimary),
                            modifier = Modifier.fillMaxWidth().testTag("open_netguard_shizuku_btn")
                        ) {
                            Icon(Icons.Rounded.Security, null, tint = Color.White)
                            Spacer(Modifier.width(8.dp))
                            Text("NEXORA Net Guard & Shizuku Console", color = Color.White)
                        }
                        OutlinedButton(
                            onClick = { context.startActivity(PermissionManager.openOemAutostartIntent(context)) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.BatteryChargingFull, null)
                            Spacer(Modifier.width(8.dp))
                            Text("OEM Autostart & Background Health")
                        }
                    }
                }
            }

            // JIT Permissions Matrix
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.permissions_center), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    TextButton(onClick = { permMatrix = PermissionManager.buildMatrix(context) }) {
                        Text("Refresh")
                    }
                }
            }

            items(permMatrix, key = { it.id }) { item ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (item.isGranted) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                            contentDescription = null,
                            tint = if (item.isGranted) NexoraEmeraldNeon else ext.warning
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.title, style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = if (item.isGranted) item.rationale else item.fallbackNote,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (!item.isGranted) {
                            TextButton(onClick = {
                                when (item.id) {
                                    "notifications" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                    "battery" -> context.startActivity(PermissionManager.openBatteryOptimizationIntent(context))
                                    "overlay" -> context.startActivity(PermissionManager.openOverlaySettingsIntent(context))
                                    "dnd" -> context.startActivity(PermissionManager.openDndPolicyIntent())
                                    "exact_alarm" -> context.startActivity(PermissionManager.openExactAlarmIntent(context))
                                    "usage" -> context.startActivity(PermissionManager.openUsageAccessIntent())
                                    else -> context.startActivity(PermissionManager.openAppSettingsIntent(context))
                                }
                            }) {
                                Text("Configure")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showBackupDialog) {
        AlertDialog(
            onDismissRequest = { showBackupDialog = false },
            title = { Text("Encrypt Local Backup") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Uses PBKDF2-HMAC-SHA256 (120k rounds) + AES-256-GCM.")
                    OutlinedTextField(
                        value = backupPassphrase,
                        onValueChange = { backupPassphrase = it },
                        label = { Text("Passphrase (min 8 chars)") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = backupPassphrase.length >= 8,
                    onClick = {
                        val pass = backupPassphrase
                        showBackupDialog = false
                        scope.launch {
                            onExportBackup(pass).onSuccess { blob ->
                                pendingBackupBytes = blob
                                createBackupDocLauncher.launch("nexora_backup_${System.currentTimeMillis()}.nxbk")
                            }.onFailure {
                                backupStatus = "Backup error: ${it.message}"
                            }
                        }
                    }
                ) { Text("Export") }
            },
            dismissButton = {
                TextButton(onClick = { showBackupDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
