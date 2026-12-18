package com.example.network

import android.content.Intent
import android.net.VpnService
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer

/**
 * Local-only DNS-protection VpnService (opt-in).
 * Intercepts UDP port-53 queries sent to the tunnel DNS IP and resolves them over HTTPS (DoH).
 * Honesty notice: This local tunnel protects DNS queries only; it does not mask IP identity or encrypt third-party traffic.
 */
class NexoraNetGuardVpnService : VpnService() {

    private var vpnInterface: ParcelFileDescriptor? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var tunnelJob: Job? = null

    private val dohHttp = OkHttpClient.Builder().build()

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopTunnel()
            stopSelf()
            return START_NOT_STICKY
        }
        val dohUrl = intent?.getStringExtra(EXTRA_DOH_URL) ?: "https://cloudflare-dns.com/dns-query"
        startTunnel(dohUrl)
        return START_STICKY
    }

    private fun startTunnel(dohUrl: String) {
        if (vpnInterface != null) return
        val builder = Builder()
            .setSession("NEXORA Net Guard (DNS DoH)")
            .setMtu(1500)
            .addAddress("10.111.222.1", 32)
            .addDnsServer("10.111.222.2")
            .addRoute("10.111.222.2", 32)

        // Exclude NEXORA itself so DoH HTTPS requests do not loop through the TUN
        runCatching { builder.addDisallowedApplication(packageName) }

        vpnInterface = builder.establish() ?: return
        _isRunning.value = true

        tunnelJob = serviceScope.launch {
            val fd = vpnInterface?.fileDescriptor ?: return@launch
            val input = FileInputStream(fd)
            val output = FileOutputStream(fd)
            val packet = ByteArray(32767)

            while (isActive) {
                val length = runCatching { input.read(packet) }.getOrDefault(-1)
                if (length <= 0) continue
                // Parse IPv4 + UDP port 53 DNS query and answer over DoH
                val response = processIpv4DnsPacket(packet, length, dohUrl)
                if (response != null) {
                    runCatching { output.write(response) }
                    _queriesProtected.value += 1
                }
            }
        }
    }

    private fun processIpv4DnsPacket(raw: ByteArray, len: Int, dohUrl: String): ByteArray? {
        if (len < 28) return null
        val version = (raw[0].toInt() ushr 4) and 0x0F
        if (version != 4) return null
        val ihl = (raw[0].toInt() and 0x0F) * 4
        val proto = raw[9].toInt() and 0xFF
        if (proto != 17 || len < ihl + 8) return null // UDP only

        val dstPort = ((raw[ihl + 2].toInt() and 0xFF) shl 8) or (raw[ihl + 3].toInt() and 0xFF)
        if (dstPort != 53) return null

        val dnsOffset = ihl + 8
        val dnsPayload = raw.copyOfRange(dnsOffset, len)
        val dnsReply = queryDohWireFormat(dnsPayload, dohUrl) ?: return null

        // Build swapped IPv4 + UDP response packet
        val totalLen = 20 + 8 + dnsReply.size
        val out = ByteArray(totalLen)
        out[0] = 0x45.toByte()
        out[2] = (totalLen ushr 8).toByte()
        out[3] = (totalLen and 0xFF).toByte()
        out[8] = 64.toByte() // TTL
        out[9] = 17.toByte() // UDP
        // Swap src and dst IPs
        System.arraycopy(raw, 16, out, 12, 4)
        System.arraycopy(raw, 12, out, 16, 4)
        val ipSum = ipChecksum(out, 20)
        out[10] = (ipSum ushr 8).toByte()
        out[11] = (ipSum and 0xFF).toByte()

        // Swap UDP ports
        out[20] = raw[ihl + 2]
        out[21] = raw[ihl + 3]
        out[22] = raw[ihl]
        out[23] = raw[ihl + 1]
        val udpLen = 8 + dnsReply.size
        out[24] = (udpLen ushr 8).toByte()
        out[25] = (udpLen and 0xFF).toByte()
        System.arraycopy(dnsReply, 0, out, 28, dnsReply.size)
        return out
    }

    private fun queryDohWireFormat(dnsWire: ByteArray, dohUrl: String): ByteArray? {
        return runCatching {
            val req = Request.Builder()
                .url(dohUrl)
                .addHeader("Accept", "application/dns-message")
                .post(dnsWire.toRequestBody("application/dns-message".toMediaType()))
                .build()
            dohHttp.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.bytes() else null
            }
        }.getOrNull()
    }

    private fun ipChecksum(buf: ByteArray, len: Int): Int {
        var sum = 0
        var i = 0
        while (i < len) {
            if (i == 10) {
                i += 2
                continue
            }
            val word = ((buf[i].toInt() and 0xFF) shl 8) or (buf[i + 1].toInt() and 0xFF)
            sum += word
            while (sum ushr 16 != 0) sum = (sum and 0xFFFF) + (sum ushr 16)
            i += 2
        }
        return sum.inv() and 0xFFFF
    }

    private fun stopTunnel() {
        tunnelJob?.cancel()
        tunnelJob = null
        runCatching { vpnInterface?.close() }
        vpnInterface = null
        _isRunning.value = false
    }

    override fun onDestroy() {
        stopTunnel()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.example.netguard.START"
        const val ACTION_STOP = "com.example.netguard.STOP"
        const val EXTRA_DOH_URL = "doh_url"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        private val _queriesProtected = MutableStateFlow(0)
        val queriesProtected: StateFlow<Int> = _queriesProtected.asStateFlow()
    }
}
