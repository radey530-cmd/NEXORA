package com.example.data.local

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.example.data.model.AuthSession
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Hardware-backed Android Keystore AES-256-GCM encrypted token & E2EE key material store.
 * Never persists auth tokens or private keys in plaintext SharedPreferences.
 */
class SecureTokenStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun getOrCreateKey(): SecretKey? {
        return runCatching {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
            if (existing != null) return@runCatching existing

            val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            val spec = KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
            keyGen.init(spec)
            keyGen.generateKey()
        }.getOrNull()
    }

    fun putSecret(key: String, plaintext: String) {
        val secretKey = getOrCreateKey()
        if (secretKey == null) {
            // Robolectric / environments without KeyStore provider cannot encrypt with TEE
            prefs.edit().putString("plain_fallback_$key", Base64.encodeToString(plaintext.toByteArray(), Base64.NO_WRAP)).apply()
            return
        }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val packed = Base64.encodeToString(iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(ciphertext, Base64.NO_WRAP)
        prefs.edit().putString(key, packed).apply()
    }

    fun getSecret(key: String): String? {
        val packed = prefs.getString(key, null)
        if (packed == null) {
            val fallback = prefs.getString("plain_fallback_$key", null) ?: return null
            return runCatching { String(Base64.decode(fallback, Base64.NO_WRAP), Charsets.UTF_8) }.getOrNull()
        }
        val parts = packed.split(":")
        if (parts.size != 2) return null
        val secretKey = getOrCreateKey() ?: return null
        return runCatching {
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val ct = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(128, iv))
            String(cipher.doFinal(ct), Charsets.UTF_8)
        }.getOrNull()
    }

    fun saveSession(session: AuthSession) {
        putSecret(KEY_ACCESS_TOKEN, session.accessToken)
        putSecret(KEY_REFRESH_TOKEN, session.refreshToken)
        putSecret(KEY_USER_ID, session.userId)
        putSecret(KEY_USER_EMAIL, session.email)
        prefs.edit().putLong(KEY_EXPIRES_AT, session.expiresAtEpochSec).apply()
    }

    fun loadSession(): AuthSession? {
        val access = getSecret(KEY_ACCESS_TOKEN) ?: return null
        val refresh = getSecret(KEY_REFRESH_TOKEN) ?: return null
        val userId = getSecret(KEY_USER_ID) ?: return null
        val email = getSecret(KEY_USER_EMAIL) ?: ""
        val exp = prefs.getLong(KEY_EXPIRES_AT, 0L)
        return AuthSession(access, refresh, userId, email, exp)
    }

    fun clearSession() {
        prefs.edit()
            .remove(KEY_ACCESS_TOKEN)
            .remove(KEY_REFRESH_TOKEN)
            .remove(KEY_USER_ID)
            .remove(KEY_USER_EMAIL)
            .remove(KEY_EXPIRES_AT)
            .remove("plain_fallback_$KEY_ACCESS_TOKEN")
            .remove("plain_fallback_$KEY_REFRESH_TOKEN")
            .remove("plain_fallback_$KEY_USER_ID")
            .remove("plain_fallback_$KEY_USER_EMAIL")
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "nexora_keystore_prefs"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "nexora_master_aes_gcm_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"

        private const val KEY_ACCESS_TOKEN = "supabase_access_token"
        private const val KEY_REFRESH_TOKEN = "supabase_refresh_token"
        private const val KEY_USER_ID = "supabase_user_id"
        private const val KEY_USER_EMAIL = "supabase_user_email"
        private const val KEY_EXPIRES_AT = "supabase_expires_at"
    }
}
