package com.example.ui.screens

import android.app.Activity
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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.VpnLock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.NetGuardLogEntity
import com.example.data.model.DohProvider
import com.example.network.LiveNetworkSnapshot
import com.example.permissions.PermissionManager
import com.example.shizuku.ShizukuProofEntry
import com.example.shizuku.ShizukuSelfCheck
import com.example.shizuku.ShizukuState
import com.example.ui.components.NexoraTopBar
import com.example.ui.theme.LocalNexoraColors
import com.example.ui.theme.NexoraCyan
import com.example.ui.theme.NexoraEmeraldNeon
import com.example.ui.theme.NexoraEmeraldPrimary

@Composable
fun NetGuardShizukuScreen(
    snapshot: LiveNetworkSnapshot,
    selectedDoh: DohProvider,
    vpnRunning: Boolean,
    queriesProtected: Int,
    diagnosticRunning: Boolean,
    netGuardLogs: List<NetGuardLogEntity>,
    shizukuState: ShizukuState,
    shizukuSelfCheck: ShizukuSelfCheck,
    shizukuProofs: List<ShizukuProofEntry>,
    isSoundMuted: Boolean,
    onToggleSoundMute: () -> Unit,
    onBack: () -> Unit,
    onRefreshNetwork: () -> Unit,
    onSelectDoh: (DohProvider) -> Unit,
    onRunDiagnostic: (String) -> Unit,
    onStartVpn: () -> Unit,
    onStopVpn: () -> Unit,
    onRefreshShizuku: () -> Unit,
    onRequestShizukuPerm: () -> Unit,
    onApplyShizukuOpt: () -> Unit,
    onRunShizukuNetDiag: () -> Unit
) {
    val context = LocalContext.current
    val ext = LocalNexoraColors.current

    val vpnPrepareLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            onStartVpn()
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        NexoraTopBar(
            title = "Net Guard & Shizuku",
            subtitle = "Real DoH DNS · ConnectivityManager · Optional Shizuku",
            onBack = onBack,
            isSoundMuted = isSoundMuted,
            onToggleSoundMute = onToggleSoundMute
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. NEXORA Net Guard Section
            item {
                Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.VpnLock, null, tint = NexoraEmeraldNeon)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.net_guard_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        }
                        Text(
                            text = "Honest disclosure: Net Guard local VPN protects DNS lookups via DNS-over-HTTPS only. It does NOT hide IP identity or encrypt third-party traffic.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = ext.warning
                        )

                        Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                            Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Transport: ${snapshot.transportLabel} | Validated: ${snapshot.validatedInternet}", style = MaterialTheme.typography.labelLarge)
                                Text("Metered: ${snapshot.isMetered} | Down: ${snapshot.downstreamKbps} kbps | Up: ${snapshot.upstreamKbps} kbps", style = MaterialTheme.typography.bodyMedium)
                                Text("Local DNS Tunnel: ${if (vpnRunning) "ACTIVE ($queriesProtected queries protected)" else "STOPPED"}", style = MaterialTheme.typography.labelLarge, color = if (vpnRunning) NexoraEmeraldNeon else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Dns, null, tint = NexoraCyan)
                            Spacer(Modifier.width(6.dp))
                            Text("DoH Provider:", style = MaterialTheme.typography.labelLarge)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            DohProvider.entries.forEach { provider ->
                                FilterChip(
                                    selected = selectedDoh == provider,
                                    onClick = { onSelectDoh(provider) },
                                    label = { Text(provider.label.substringBefore(" ")) }
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    if (vpnRunning) {
                                        onStopVpn()
                                    } else {
                                        val prep = PermissionManager.prepareVpnIntent(context)
                                        if (prep != null) vpnPrepareLauncher.launch(prep) else onStartVpn()
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = if (vpnRunning) ext.danger else NexoraEmeraldPrimary),
                                modifier = Modifier.weight(1f).testTag("netguard_vpn_toggle_btn")
                            ) {
                                Text(if (vpnRunning) "Stop DNS VPN" else "Enable DNS VPN", color = Color.White)
                            }

                            OutlinedButton(
                                onClick = {
                                    onRefreshNetwork()
                                    onRunDiagnostic(if (vpnRunning) "AFTER" else "BEFORE")
                                },
                                enabled = !diagnosticRunning,
                                modifier = Modifier.weight(1f).testTag("netguard_probe_btn")
                            ) {
                                Icon(Icons.Rounded.NetworkCheck, null)
                                Spacer(Modifier.width(4.dp))
                                Text(if (diagnosticRunning) "Probing…" else "Run Speed/DNS Test")
                            }
                        }
                    }
                }
            }

            if (netGuardLogs.isNotEmpty()) {
                item { Text("Net Guard Before/After Reports (Room)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
                items(netGuardLogs.take(6), key = { it.id }) { log ->
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                            Text("[${log.phase}] ${log.dnsProvider} · VPN=${log.vpnActive}", fontWeight = FontWeight.Bold, color = NexoraCyan)
                            Text(log.summary, style = MaterialTheme.typography.bodyMedium)
                            Text("Throughput: ${log.throughputKbps} kbps · Net: ${log.networkType}", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }

            // 2. Real Shizuku Full-Surface Section
            item {
                Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Terminal, null, tint = NexoraEmeraldNeon)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.shizuku_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        }
                        Text(
                            text = "Optional: improves NEXORA's own background delivery/whitelist & reads network diagnostics. Never required for messaging and never accesses other apps' data.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        // Single StateFlow status indicator
                        val stateLabel = when (shizukuState) {
                            is ShizukuState.Offline -> "Offline"
                            is ShizukuState.WaitingPermission -> "Waiting Permission"
                            is ShizukuState.Binding -> "Binding UserService…"
                            is ShizukuState.Verifying -> "Verifying probe(id)…"
                            is ShizukuState.Connected -> "Connected (uid=${shizukuState.uid})"
                            is ShizukuState.Failed -> "Failed: ${shizukuState.reason}"
                        }
                        Text("State: $stateLabel", style = MaterialTheme.typography.titleMedium, color = if (shizukuState is ShizukuState.Connected) NexoraEmeraldNeon else ext.warning)

                        // Green/Red Self-Check Checklist
                        SelfCheckRow("Shizuku App Installed", shizukuSelfCheck.shizukuInstalled)
                        SelfCheckRow("Binder Alive (pingBinder)", shizukuSelfCheck.binderAlive)
                        SelfCheckRow("Shizuku Permission Granted", shizukuSelfCheck.permissionGranted)
                        SelfCheckRow("AIDL UserService Bound", shizukuSelfCheck.userServiceBound)
                        SelfCheckRow("Probe `id` Exit = 0", shizukuSelfCheck.probeExitZero)
                        Text(shizukuSelfCheck.summaryReason, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onRefreshShizuku,
                                colors = ButtonDefaults.buttonColors(containerColor = NexoraEmeraldPrimary),
                                modifier = Modifier.weight(1f).testTag("shizuku_refresh_btn")
                            ) {
                                Text("Check & Bind", color = Color.White)
                            }
                            OutlinedButton(
                                onClick = {
                                    if (shizukuSelfCheck.binderAlive && !shizukuSelfCheck.permissionGranted) {
                                        onRequestShizukuPerm()
                                    } else {
                                        context.startActivity(PermissionManager.openShizukuInstallOrLaunchIntent(context))
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(if (shizukuSelfCheck.binderAlive) "Grant Perm" else "Open Shizuku")
                            }
                        }

                        if (shizukuState is ShizukuState.Connected) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = onApplyShizukuOpt, modifier = Modifier.weight(1f)) {
                                    Text("Whitelist NEXORA")
                                }
                                OutlinedButton(onClick = onRunShizukuNetDiag, modifier = Modifier.weight(1f)) {
                                    Text("dumpsys net")
                                }
                            }
                        }
                    }
                }
            }

            if (shizukuProofs.isNotEmpty()) {
                item { Text("Shizuku Live Proof Console", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
                items(shizukuProofs) { proof ->
                    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0A1422))) {
                        Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("$ ${proof.command}  [exit=${proof.exitCode}]", fontFamily = FontFamily.Monospace, color = if (proof.exitCode == 0) NexoraEmeraldNeon else ext.danger)
                            if (proof.stdout.isNotBlank()) Text("stdout: ${proof.stdout.take(400)}", fontFamily = FontFamily.Monospace, color = Color.White, style = MaterialTheme.typography.labelSmall)
                            if (proof.stderr.isNotBlank()) Text("stderr: ${proof.stderr}", fontFamily = FontFamily.Monospace, color = ext.danger, style = MaterialTheme.typography.labelSmall)
                            if (proof.readBack.isNotBlank()) Text("read-back: ${proof.readBack}", fontFamily = FontFamily.Monospace, color = NexoraCyan, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SelfCheckRow(label: String, ok: Boolean) {
    val ext = LocalNexoraColors.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(
            imageVector = if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.Error,
            contentDescription = null,
            tint = if (ok) NexoraEmeraldNeon else ext.danger
        )
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}
