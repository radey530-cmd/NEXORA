package com.example.calls

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.nio.ByteBuffer
import java.security.SecureRandom

data class StunBindingResult(
    val reflexiveIp: String,
    val reflexivePort: Int,
    val serverUsed: String,
    val rttMs: Long
)

/**
 * Pure-Kotlin RFC 5389 UDP STUN Binding Request client for ICE reflexive address discovery.
 */
object StunClient {
    private const val STUN_BINDING_REQUEST = 0x0001
    private const val STUN_BINDING_RESPONSE = 0x0101
    private const val MAGIC_COOKIE = 0x2112A442
    private const val ATTR_MAPPED_ADDRESS = 0x0001
    private const val ATTR_XOR_MAPPED_ADDRESS = 0x0020

    suspend fun discoverReflexiveAddress(
        stunHost: String = "stun.l.google.com",
        stunPort: Int = 19302
    ): Result<StunBindingResult> = withContext(Dispatchers.IO) {
        runCatching {
            val txId = ByteArray(12).also { SecureRandom().nextBytes(it) }
            val request = ByteBuffer.allocate(20).apply {
                putShort(STUN_BINDING_REQUEST.toShort())
                putShort(0) // message length
                putInt(MAGIC_COOKIE)
                put(txId)
            }.array()

            val start = System.currentTimeMillis()
            val address = InetAddress.getByName(stunHost)
            DatagramSocket().use { socket ->
                socket.soTimeout = 3000
                socket.send(DatagramPacket(request, request.size, address, stunPort))
                val rx = ByteArray(512)
                val rxPacket = DatagramPacket(rx, rx.size)
                socket.receive(rxPacket)
                val rtt = (System.currentTimeMillis() - start).coerceAtLeast(1L)
                parseBindingResponse(rx, rxPacket.length, "$stunHost:$stunPort", rtt)
            }
        }
    }

    private fun parseBindingResponse(buf: ByteArray, len: Int, server: String, rtt: Long): StunBindingResult {
        val bb = ByteBuffer.wrap(buf, 0, len)
        val msgType = bb.short.toInt() and 0xFFFF
        require(msgType == STUN_BINDING_RESPONSE) { "Unexpected STUN response type $msgType" }
        val bodyLen = bb.short.toInt() and 0xFFFF
        val cookie = bb.int
        require(cookie == MAGIC_COOKIE) { "Invalid STUN magic cookie" }
        bb.position(20)

        val end = minOf(len, 20 + bodyLen)
        while (bb.position() + 4 <= end) {
            val attrType = bb.short.toInt() and 0xFFFF
            val attrLen = bb.short.toInt() and 0xFFFF
            val valueStart = bb.position()
            if (valueStart + attrLen > end) break

            if (attrType == ATTR_XOR_MAPPED_ADDRESS && attrLen >= 8) {
                bb.get() // reserved
                val family = bb.get().toInt() and 0xFF
                val xPort = bb.short.toInt() and 0xFFFF
                if (family == 0x01) {
                    val port = xPort xor (MAGIC_COOKIE ushr 16)
                    val ipInt = bb.int xor MAGIC_COOKIE
                    val ipBytes = byteArrayOf(
                        ((ipInt ushr 24) and 0xFF).toByte(),
                        ((ipInt ushr 16) and 0xFF).toByte(),
                        ((ipInt ushr 8) and 0xFF).toByte(),
                        (ipInt and 0xFF).toByte()
                    )
                    return StunBindingResult(InetAddress.getByAddress(ipBytes).hostAddress ?: "", port, server, rtt)
                }
            } else if (attrType == ATTR_MAPPED_ADDRESS && attrLen >= 8) {
                bb.get()
                val family = bb.get().toInt() and 0xFF
                val port = bb.short.toInt() and 0xFFFF
                if (family == 0x01) {
                    val ipBytes = ByteArray(4)
                    bb.get(ipBytes)
                    return StunBindingResult(InetAddress.getByAddress(ipBytes).hostAddress ?: "", port, server, rtt)
                }
            }
            val padded = (attrLen + 3) and 3.inv()
            bb.position(minOf(end, valueStart + padded))
        }
        throw IllegalStateException("STUN response contained no mapped address")
    }
}
