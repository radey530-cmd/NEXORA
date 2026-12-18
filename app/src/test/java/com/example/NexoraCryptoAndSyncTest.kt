package com.example

import android.content.Context
import android.util.Base64
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.SecureTokenStore
import com.example.security.CryptoManager
import com.example.security.QrCodeUtils
import com.google.crypto.tink.subtle.X25519
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NexoraCryptoAndSyncTest {

    private fun newCrypto(): CryptoManager {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        return CryptoManager(SecureTokenStore(ctx))
    }

    @Test
    fun `encrypt and decrypt message preserves UTF8 Arabic and English with UUID AAD`() {
        val crypto = newCrypto()
        val peerPriv = X25519.generatePrivateKey()
        val peerPubB64 = Base64.encodeToString(X25519.publicFromPrivate(peerPriv), Base64.NO_WRAP)
        val convKey = crypto.deriveConversationKey(peerPubB64)
        val msgUuid = UUID.randomUUID().toString()
        val original = "مرحباً NEXORA! Encrypted E2EE payload 🔒"

        val cipher = crypto.encryptMessage(original, convKey, msgUuid)
        assertTrue(cipher.startsWith("NXE2E1:"))
        assertNotEquals(original, cipher)

        val decrypted = crypto.decryptMessage(cipher, convKey, msgUuid)
        assertEquals(original, decrypted)

        // Tampered / mismatched UUID must fail authentication
        val wrongUuid = crypto.decryptMessage(cipher, convKey, UUID.randomUUID().toString())
        assertNotEquals(original, wrongUuid)
    }

    @Test
    fun `safety numbers are symmetric regardless of argument order`() {
        val crypto = newCrypto()
        val pubA = X25519.publicFromPrivate(X25519.generatePrivateKey())
        val pubB = X25519.publicFromPrivate(X25519.generatePrivateKey())

        val sn1 = crypto.computeSafetyNumber("user-a", pubA, "user-b", pubB)
        val sn2 = crypto.computeSafetyNumber("user-b", pubB, "user-a", pubA)
        assertEquals(sn1, sn2)
        assertEquals(60, sn1.count { it.isDigit() })
    }

    @Test
    fun `per-file encryption produces valid SHA-256 and decrypts identically`() {
        val crypto = newCrypto()
        val convKey = crypto.deriveConversationKey(null)
        val payload = "NEXORA_MEDIA_BINARY_TEST_1234567890".toByteArray()

        val encrypted = crypto.encryptFileBytes(payload, convKey)
        assertEquals(64, encrypted.sha256Hex.length)
        assertEquals(encrypted.sha256Hex, crypto.sha256Hex(encrypted.encryptedBytes))

        val restored = crypto.decryptFileBytes(encrypted.encryptedBytes, encrypted.wrappedFileKeyB64, convKey)
        assertArrayEquals(payload, restored)
    }

    @Test
    fun `encrypted local backup round-trip succeeds with matching passphrase`() {
        val crypto = newCrypto()
        val data = "1700000|conv-1|Ali|Hello World"
        val blob = crypto.encryptLocalBackup(data, "StrongPassphrase!2026")
        val decoded = crypto.decryptLocalBackup(blob, "StrongPassphrase!2026")
        assertEquals(data, decoded)
    }

    @Test
    fun `qr bitmap generates cleanly for NX invite code`() {
        val bmp = QrCodeUtils.generateQrBitmap("nexora://invite/NX-7K92-PQ41", 256)
        assertNotNull(bmp)
        assertEquals(256, bmp!!.width)
        assertEquals(256, bmp.height)
    }
}
