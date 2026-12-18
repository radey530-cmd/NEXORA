package com.example.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Authenticated PostgREST + Edge Functions transport for Supabase.
 */
class SupabaseRestClient(val http: OkHttpClient) {

    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    suspend fun get(pathAndQuery: String, accessToken: String): Result<String> = withContext(Dispatchers.IO) {
        if (!SupabaseConfig.isConfigured) return@withContext Result.failure(SupabaseNotConfiguredException())
        val req = Request.Builder()
            .url("${SupabaseConfig.url}/rest/v1/$pathAndQuery")
            .addHeader("apikey", SupabaseConfig.anonKey)
            .addHeader("Authorization", "Bearer $accessToken")
            .get()
            .build()
        execute(req)
    }

    suspend fun post(
        path: String,
        bodyJson: String,
        accessToken: String,
        prefer: String = "return=representation"
    ): Result<String> = withContext(Dispatchers.IO) {
        if (!SupabaseConfig.isConfigured) return@withContext Result.failure(SupabaseNotConfiguredException())
        val req = Request.Builder()
            .url("${SupabaseConfig.url}/rest/v1/$path")
            .addHeader("apikey", SupabaseConfig.anonKey)
            .addHeader("Authorization", "Bearer $accessToken")
            .addHeader("Content-Type", "application/json")
            .addHeader("Prefer", prefer)
            .post(bodyJson.toRequestBody(jsonMedia))
            .build()
        execute(req)
    }

    suspend fun patch(
        pathAndFilter: String,
        bodyJson: String,
        accessToken: String,
        prefer: String = "return=representation"
    ): Result<String> = withContext(Dispatchers.IO) {
        if (!SupabaseConfig.isConfigured) return@withContext Result.failure(SupabaseNotConfiguredException())
        val req = Request.Builder()
            .url("${SupabaseConfig.url}/rest/v1/$pathAndFilter")
            .addHeader("apikey", SupabaseConfig.anonKey)
            .addHeader("Authorization", "Bearer $accessToken")
            .addHeader("Content-Type", "application/json")
            .addHeader("Prefer", prefer)
            .patch(bodyJson.toRequestBody(jsonMedia))
            .build()
        execute(req)
    }

    suspend fun delete(pathAndFilter: String, accessToken: String): Result<String> = withContext(Dispatchers.IO) {
        if (!SupabaseConfig.isConfigured) return@withContext Result.failure(SupabaseNotConfiguredException())
        val req = Request.Builder()
            .url("${SupabaseConfig.url}/rest/v1/$pathAndFilter")
            .addHeader("apikey", SupabaseConfig.anonKey)
            .addHeader("Authorization", "Bearer $accessToken")
            .delete()
            .build()
        execute(req)
    }

    suspend fun invokeFunction(
        functionName: String,
        bodyJson: String,
        accessToken: String
    ): Result<String> = withContext(Dispatchers.IO) {
        if (!SupabaseConfig.isConfigured) return@withContext Result.failure(SupabaseNotConfiguredException())
        val req = Request.Builder()
            .url("${SupabaseConfig.url}/functions/v1/$functionName")
            .addHeader("apikey", SupabaseConfig.anonKey)
            .addHeader("Authorization", "Bearer $accessToken")
            .addHeader("Content-Type", "application/json")
            .post(bodyJson.toRequestBody(jsonMedia))
            .build()
        execute(req)
    }

    suspend fun rpc(
        functionName: String,
        bodyJson: String,
        accessToken: String
    ): Result<String> = withContext(Dispatchers.IO) {
        if (!SupabaseConfig.isConfigured) return@withContext Result.failure(SupabaseNotConfiguredException())
        val req = Request.Builder()
            .url("${SupabaseConfig.url}/rest/v1/rpc/$functionName")
            .addHeader("apikey", SupabaseConfig.anonKey)
            .addHeader("Authorization", "Bearer $accessToken")
            .addHeader("Content-Type", "application/json")
            .post(bodyJson.toRequestBody(jsonMedia))
            .build()
        execute(req)
    }

    private fun execute(req: Request): Result<String> {
        return runCatching {
            http.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Supabase HTTP ${resp.code}: $text")
                }
                text
            }
        }
    }
}
