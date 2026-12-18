package com.example.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.example.data.local.NetGuardDao
import com.example.data.local.NetGuardLogEntity
import com.example.data.model.DohProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.dnsoverhttps.DnsOverHttps
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.TimeUnit
import kotlin.system.measureTimeMillis

data class LiveNetworkSnapshot(
    val isConnected: Boolean,
    val transportLabel: String,
    val isMetered: Boolean,
    val downstreamKbps: Int,
    val upstreamKbps: Int,
    val validatedInternet: Boolean
)

class NetGuardDnsProvider(
    private val context: Context,
    private val netGuardDao: NetGuardDao
) {
    @Volatile
    var currentProvider: DohProvider = DohProvider.CLOUDFLARE

    private val bootstrapClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    private val cloudflareDoh: Dns by lazy {
        DnsOverHttps.Builder()
            .client(bootstrapClient)
            .url("https://cloudflare-dns.com/dns-query".toHttpUrl())
            .bootstrapDnsHosts(
                InetAddress.getByName("1.1.1.1"),
                InetAddress.getByName("1.0.0.1")
            )
            .build()
    }

    private val quad9Doh: Dns by lazy {
        DnsOverHttps.Builder()
            .client(bootstrapClient)
            .url("https://dns.quad9.net/dns-query".toHttpUrl())
            .bootstrapDnsHosts(
                InetAddress.getByName("9.9.9.9"),
                InetAddress.getByName("149.112.112.112")
            )
            .build()
    }

    private val dynamicDns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            return when (currentProvider) {
                DohProvider.CLOUDFLARE -> runCatching { cloudflareDoh.lookup(hostname) }.getOrElse { Dns.SYSTEM.lookup(hostname) }
                DohProvider.QUAD9 -> runCatching { quad9Doh.lookup(hostname) }.getOrElse { Dns.SYSTEM.lookup(hostname) }
                DohProvider.SYSTEM -> Dns.SYSTEM.lookup(hostname)
            }
        }
    }

    val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(dynamicDns)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    fun getLiveSnapshot(): LiveNetworkSnapshot {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val active = cm.activeNetwork ?: return LiveNetworkSnapshot(false, "Offline", true, 0, 0, false)
        val caps = cm.getNetworkCapabilities(active) ?: return LiveNetworkSnapshot(false, "No Capabilities", true, 0, 0, false)
        val transport = when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN Tunnel"
            else -> "Other"
        }
        val metered = !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        val validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        return LiveNetworkSnapshot(
            isConnected = true,
            transportLabel = transport,
            isMetered = metered,
            downstreamKbps = caps.linkDownstreamBandwidthKbps,
            upstreamKbps = caps.linkUpstreamBandwidthKbps,
            validatedInternet = validated
        )
    }

    /**
     * Executes genuine DNS lookup + TCP RTT + HTTPS throughput measurement and persists to Room.
     */
    suspend fun runDiagnostic(phase: String, vpnActive: Boolean, probeHost: String = "cloudflare.com"): NetGuardLogEntity =
        withContext(Dispatchers.IO) {
            val snap = getLiveSnapshot()
            var resolvedAddress: InetAddress? = null
            val dnsMs = measureTimeMillis {
                resolvedAddress = runCatching { dynamicDns.lookup(probeHost).firstOrNull() }.getOrNull()
            }

            val tcpMs = if (resolvedAddress != null) {
                measureTimeMillis {
                    runCatching {
                        Socket().use { s ->
                            s.connect(InetSocketAddress(resolvedAddress, 443), 3000)
                        }
                    }
                }
            } else {
                -1L
            }

            var throughputKbps = 0L
            val fetchErr = runCatching {
                val req = Request.Builder().url("https://1.1.1.1/cdn-cgi/trace").get().build()
                val elapsed = measureTimeMillis {
                    httpClient.newCall(req).execute().use { resp ->
                        val bytes = resp.body?.bytes()?.size ?: 0
                        if (bytes > 0) {
                            throughputKbps = ((bytes * 8L) / 1L).coerceAtLeast(1L)
                        }
                    }
                }.coerceAtLeast(1L)
                throughputKbps = (throughputKbps * 1000L / elapsed).coerceAtLeast(1L)
            }.exceptionOrNull()?.message

            val summary = if (resolvedAddress != null && tcpMs >= 0) {
                "Resolved $probeHost -> ${resolvedAddress.hostAddress} | DNS ${dnsMs}ms | TCP ${tcpMs}ms"
            } else {
                "Probe failed: ${fetchErr ?: "No route"}"
            }

            val entity = NetGuardLogEntity(
                phase = phase,
                networkType = snap.transportLabel,
                dnsProvider = currentProvider.label,
                dnsLookupMs = dnsMs,
                tcpLatencyMs = tcpMs,
                throughputKbps = throughputKbps,
                vpnActive = vpnActive,
                summary = summary
            )
            netGuardDao.insertLog(entity)
            entity
        }
}
