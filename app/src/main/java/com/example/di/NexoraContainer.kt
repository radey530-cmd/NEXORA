package com.example.di

import android.content.Context
import com.example.calls.WebRtcCallManager
import com.example.data.local.NexoraDatabase
import com.example.data.local.PreferencesManager
import com.example.data.local.SecureTokenStore
import com.example.data.remote.SupabaseAuthClient
import com.example.data.remote.SupabaseRealtimeClient
import com.example.data.remote.SupabaseRestClient
import com.example.data.remote.SupabaseStorageClient
import com.example.data.repository.AuthRepository
import com.example.data.repository.ChatRepository
import com.example.data.repository.FriendsRepository
import com.example.data.repository.MediaRepository
import com.example.nearby.NearbyBridgeManager
import com.example.network.NetGuardDnsProvider
import com.example.network.NetworkMonitor
import com.example.security.CryptoManager
import com.example.shizuku.ShizukuManager

class NexoraContainer(context: Context) {
    val appContext: Context = context.applicationContext
    val database: NexoraDatabase = NexoraDatabase.getInstance(appContext)
    val preferencesManager: PreferencesManager = PreferencesManager(appContext)
    val tokenStore: SecureTokenStore = SecureTokenStore(appContext)
    val cryptoManager: CryptoManager = CryptoManager(tokenStore)
    val networkMonitor: NetworkMonitor = NetworkMonitor(appContext)

    val netGuardDnsProvider: NetGuardDnsProvider = NetGuardDnsProvider(
        context = appContext,
        netGuardDao = database.netGuardDao()
    )

    val authClient: SupabaseAuthClient = SupabaseAuthClient(netGuardDnsProvider.httpClient)
    val restClient: SupabaseRestClient = SupabaseRestClient(netGuardDnsProvider.httpClient)
    val realtimeClient: SupabaseRealtimeClient = SupabaseRealtimeClient(netGuardDnsProvider.httpClient)
    val storageClient: SupabaseStorageClient = SupabaseStorageClient(netGuardDnsProvider.httpClient)

    val authRepository: AuthRepository = AuthRepository(
        authClient = authClient,
        restClient = restClient,
        realtimeClient = realtimeClient,
        tokenStore = tokenStore,
        preferencesManager = preferencesManager,
        cryptoManager = cryptoManager
    )

    val friendsRepository: FriendsRepository = FriendsRepository(
        restClient = restClient,
        authRepository = authRepository
    )

    val chatRepository: ChatRepository = ChatRepository(
        context = appContext,
        conversationDao = database.conversationDao(),
        messageDao = database.messageDao(),
        safetyNumberDao = database.safetyNumberDao(),
        restClient = restClient,
        realtimeClient = realtimeClient,
        authRepository = authRepository,
        cryptoManager = cryptoManager,
        networkMonitor = networkMonitor
    )

    val mediaRepository: MediaRepository = MediaRepository(
        context = appContext,
        transferDao = database.mediaTransferDao(),
        storageClient = storageClient,
        restClient = restClient,
        authRepository = authRepository,
        chatRepository = chatRepository,
        cryptoManager = cryptoManager,
        preferencesManager = preferencesManager
    )

    val nearbyManager: NearbyBridgeManager = NearbyBridgeManager(
        context = appContext,
        nearbyDao = database.nearbyDao(),
        cryptoManager = cryptoManager
    )

    val callManager: WebRtcCallManager = WebRtcCallManager(
        context = appContext,
        callHistoryDao = database.callHistoryDao(),
        restClient = restClient,
        realtimeClient = realtimeClient,
        authRepository = authRepository
    )

    val shizukuManager: ShizukuManager = ShizukuManager(appContext)
}
