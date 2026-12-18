package com.example.data.remote

import androidx.annotation.VisibleForTesting
import com.example.BuildConfig

object SupabaseConfig {
    @VisibleForTesting
    internal var testOverride: Pair<String, String>? = null

    val url: String
        get() = testOverride?.first ?: BuildConfig.SUPABASE_URL.trim().trimEnd('/').let {
            if (it.startsWith("YOUR_")) "" else it
        }

    val anonKey: String
        get() = testOverride?.second ?: BuildConfig.SUPABASE_ANON_KEY.trim().let {
            if (it.startsWith("YOUR_")) "" else it
        }

    val turnUrl: String
        get() = BuildConfig.TURN_SERVER_URL.trim().let {
            if (it.startsWith("YOUR_")) "" else it
        }

    val turnUsername: String
        get() = BuildConfig.TURN_USERNAME.trim().let {
            if (it.startsWith("YOUR_")) "" else it
        }

    val turnCredential: String
        get() = BuildConfig.TURN_CREDENTIAL.trim().let {
            if (it.startsWith("YOUR_")) "" else it
        }

    val isConfigured: Boolean
        get() = url.startsWith("https://") && anonKey.length > 20

    fun realtimeWebSocketUrl(): String {
        return "$url/realtime/v1/websocket?apikey=$anonKey&vsn=1.0.0"
    }
}

class SupabaseNotConfiguredException :
    IllegalStateException("Supabase backend is not configured. Add SUPABASE_URL and SUPABASE_ANON_KEY in AI Studio Secrets.")
