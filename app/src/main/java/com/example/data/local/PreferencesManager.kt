package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.DohProvider
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "nexora_prefs")

data class UserPreferences(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val languageCode: String = "ar",
    val isSoundMuted: Boolean = false,
    val dataSaverEnabled: Boolean = false,
    val readReceiptsEnabled: Boolean = true,
    val presenceVisibility: String = "contacts",
    val avatarVisibility: String = "everyone",
    val dohProvider: DohProvider = DohProvider.CLOUDFLARE,
    val netGuardVpnEnabled: Boolean = false,
    val smartDndEnabled: Boolean = false,
    val activeDeviceId: String = ""
)

class PreferencesManager(private val context: Context) {

    val preferencesFlow: Flow<UserPreferences> = context.dataStore.data.map { prefs ->
        UserPreferences(
            themeMode = runCatching {
                ThemeMode.valueOf(prefs[KEY_THEME_MODE] ?: ThemeMode.DARK.name)
            }.getOrDefault(ThemeMode.DARK),
            languageCode = prefs[KEY_LANGUAGE] ?: "ar",
            isSoundMuted = prefs[KEY_SOUND_MUTED] ?: false,
            dataSaverEnabled = prefs[KEY_DATA_SAVER] ?: false,
            readReceiptsEnabled = prefs[KEY_READ_RECEIPTS] ?: true,
            presenceVisibility = prefs[KEY_PRESENCE_VIS] ?: "contacts",
            avatarVisibility = prefs[KEY_AVATAR_VIS] ?: "everyone",
            dohProvider = runCatching {
                DohProvider.valueOf(prefs[KEY_DOH_PROVIDER] ?: DohProvider.CLOUDFLARE.name)
            }.getOrDefault(DohProvider.CLOUDFLARE),
            netGuardVpnEnabled = prefs[KEY_NETGUARD_VPN] ?: false,
            smartDndEnabled = prefs[KEY_SMART_DND] ?: false,
            activeDeviceId = prefs[KEY_DEVICE_ID] ?: ""
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[KEY_THEME_MODE] = mode.name }
    }

    suspend fun setLanguage(code: String) {
        context.dataStore.edit { it[KEY_LANGUAGE] = if (code == "en") "en" else "ar" }
    }

    suspend fun setSoundMuted(muted: Boolean) {
        context.dataStore.edit { it[KEY_SOUND_MUTED] = muted }
    }

    suspend fun setDataSaver(enabled: Boolean) {
        context.dataStore.edit { it[KEY_DATA_SAVER] = enabled }
    }

    suspend fun setReadReceipts(enabled: Boolean) {
        context.dataStore.edit { it[KEY_READ_RECEIPTS] = enabled }
    }

    suspend fun setPrivacy(presence: String, avatar: String) {
        context.dataStore.edit {
            it[KEY_PRESENCE_VIS] = presence
            it[KEY_AVATAR_VIS] = avatar
        }
    }

    suspend fun setDohProvider(provider: DohProvider) {
        context.dataStore.edit { it[KEY_DOH_PROVIDER] = provider.name }
    }

    suspend fun setNetGuardVpnEnabled(enabled: Boolean) {
        context.dataStore.edit { it[KEY_NETGUARD_VPN] = enabled }
    }

    suspend fun setSmartDnd(enabled: Boolean) {
        context.dataStore.edit { it[KEY_SMART_DND] = enabled }
    }

    suspend fun getOrCreateDeviceId(): String {
        var resolved = ""
        context.dataStore.edit { prefs ->
            val current = prefs[KEY_DEVICE_ID]
            if (current.isNullOrBlank()) {
                val created = java.util.UUID.randomUUID().toString()
                prefs[KEY_DEVICE_ID] = created
                resolved = created
            } else {
                resolved = current
            }
        }
        return resolved
    }

    companion object {
        private val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        private val KEY_LANGUAGE = stringPreferencesKey("language_code")
        private val KEY_SOUND_MUTED = booleanPreferencesKey("sound_muted")
        private val KEY_DATA_SAVER = booleanPreferencesKey("data_saver")
        private val KEY_READ_RECEIPTS = booleanPreferencesKey("read_receipts")
        private val KEY_PRESENCE_VIS = stringPreferencesKey("presence_visibility")
        private val KEY_AVATAR_VIS = stringPreferencesKey("avatar_visibility")
        private val KEY_DOH_PROVIDER = stringPreferencesKey("doh_provider")
        private val KEY_NETGUARD_VPN = booleanPreferencesKey("netguard_vpn")
        private val KEY_SMART_DND = booleanPreferencesKey("smart_dnd")
        private val KEY_DEVICE_ID = stringPreferencesKey("device_id")
    }
}
