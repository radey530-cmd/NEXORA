package com.example.data.remote

import com.example.data.model.AuthSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

class SupabaseAuthClient(private val http: OkHttpClient) {

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun signUp(
        email: String,
        password: String,
        fullName: String,
        username: String
    ): Result<AuthSession?> = withContext(Dispatchers.IO) {
        if (!SupabaseConfig.isConfigured) return@withContext Result.failure(SupabaseNotConfiguredException())

        val payload = JSONObject().apply {
            put("email", email.trim())
            put("password", password)
            put("data", JSONObject().apply {
                put("full_name", fullName.trim())
                put("username", username.trim().lowercase())
            })
        }.toString()

        val req = Request.Builder()
            .url("${SupabaseConfig.url}/auth/v1/signup")
            .addHeader("apikey", SupabaseConfig.anonKey)
            .addHeader("Content-Type", "application/json")
            .post(payload.toRequestBody(jsonMedia))
            .build()

        runCatching {
            http.newCall(req).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException(parseAuthError(bodyStr, resp.code))
                }
                parseSession(bodyStr, email.trim())
            }
        }
    }

    suspend fun signIn(email: String, password: String): Result<AuthSession> = withContext(Dispatchers.IO) {
        if (!SupabaseConfig.isConfigured) return@withContext Result.failure(SupabaseNotConfiguredException())

        val payload = JSONObject().apply {
            put("email", email.trim())
            put("password", password)
        }.toString()

        val req = Request.Builder()
            .url("${SupabaseConfig.url}/auth/v1/token?grant_type=password")
            .addHeader("apikey", SupabaseConfig.anonKey)
            .addHeader("Content-Type", "application/json")
            .post(payload.toRequestBody(jsonMedia))
            .build()

        runCatching {
            http.newCall(req).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException(parseAuthError(bodyStr, resp.code))
                }
                parseSession(bodyStr, email.trim())
                    ?: throw IllegalStateException("Session token missing in server response")
            }
        }
    }

    suspend fun refreshSession(refreshToken: String): Result<AuthSession> = withContext(Dispatchers.IO) {
        if (!SupabaseConfig.isConfigured) return@withContext Result.failure(SupabaseNotConfiguredException())

        val payload = JSONObject().put("refresh_token", refreshToken).toString()
        val req = Request.Builder()
            .url("${SupabaseConfig.url}/auth/v1/token?grant_type=refresh_token")
            .addHeader("apikey", SupabaseConfig.anonKey)
            .addHeader("Content-Type", "application/json")
            .post(payload.toRequestBody(jsonMedia))
            .build()

        runCatching {
            http.newCall(req).execute().use { resp ->
                val bodyStr = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw IllegalStateException(parseAuthError(bodyStr, resp.code))
                parseSession(bodyStr, "") ?: throw IllegalStateException("Unable to refresh session")
            }
        }
    }

    suspend fun sendPasswordRecovery(email: String): Result<Unit> = withContext(Dispatchers.IO) {
        if (!SupabaseConfig.isConfigured) return@withContext Result.failure(SupabaseNotConfiguredException())

        val payload = JSONObject().put("email", email.trim()).toString()
        val req = Request.Builder()
            .url("${SupabaseConfig.url}/auth/v1/recover")
            .addHeader("apikey", SupabaseConfig.anonKey)
            .addHeader("Content-Type", "application/json")
            .post(payload.toRequestBody(jsonMedia))
            .build()

        runCatching {
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException(parseAuthError(resp.body?.string().orEmpty(), resp.code))
                }
            }
        }
    }

    suspend fun signOut(accessToken: String): Result<Unit> = withContext(Dispatchers.IO) {
        if (!SupabaseConfig.isConfigured) return@withContext Result.success(Unit)

        val req = Request.Builder()
            .url("${SupabaseConfig.url}/auth/v1/logout")
            .addHeader("apikey", SupabaseConfig.anonKey)
            .addHeader("Authorization", "Bearer $accessToken")
            .post("{}".toRequestBody(jsonMedia))
            .build()

        runCatching {
            http.newCall(req).execute().close()
        }
    }

    private fun parseSession(bodyStr: String, fallbackEmail: String): AuthSession? {
        if (bodyStr.isBlank()) return null
        val root = json.parseToJsonElement(bodyStr).jsonObject
        val access = root["access_token"]?.jsonPrimitive?.content ?: return null
        val refresh = root["refresh_token"]?.jsonPrimitive?.content ?: ""
        val expiresAt = root["expires_at"]?.jsonPrimitive?.longOrNull ?: (System.currentTimeMillis() / 1000L + 3600L)
        val userObj = root["user"]?.jsonObject
        val userId = userObj?.get("id")?.jsonPrimitive?.content ?: return null
        val email = userObj["email"]?.jsonPrimitive?.content ?: fallbackEmail
        return AuthSession(access, refresh, userId, email, expiresAt)
    }

    private fun parseAuthError(body: String, code: Int): String {
        return runCatching {
            val obj = json.parseToJsonElement(body).jsonObject
            obj["msg"]?.jsonPrimitive?.content
                ?: obj["error_description"]?.jsonPrimitive?.content
                ?: obj["message"]?.jsonPrimitive?.content
                ?: "Auth error ($code)"
        }.getOrElse { "Auth error ($code)" }
    }
}
