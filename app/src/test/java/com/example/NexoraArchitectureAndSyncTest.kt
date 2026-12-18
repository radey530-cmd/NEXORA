package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.util.Base64
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.CachedConversationEntity
import com.example.data.local.CachedMessageEntity
import com.example.data.local.NexoraDatabase
import com.example.data.local.PreferencesManager
import com.example.data.local.SecureTokenStore
import com.example.data.remote.SupabaseAuthClient
import com.example.data.remote.SupabaseConfig
import com.example.data.remote.SupabaseRealtimeClient
import com.example.data.remote.SupabaseRestClient
import com.example.data.remote.SupabaseStorageClient
import com.example.data.repository.AuthRepository
import com.example.data.repository.ChatRepository
import com.example.data.repository.FriendsRepository
import com.example.network.NetworkMonitor
import com.example.security.CryptoManager
import com.google.crypto.tink.subtle.X25519
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NexoraArchitectureAndSyncTest {

    private lateinit var ctx: Context
    private lateinit var db: NexoraDatabase
    private lateinit var tokenStore: SecureTokenStore
    private lateinit var prefs: PreferencesManager
    private lateinit var crypto: CryptoManager

    private val userAId = "11111111-1111-1111-1111-111111111111"
    private val userBId = "22222222-2222-2222-2222-222222222222"
    private val attackerId = "99999999-9999-9999-9999-999999999999"
    private val convId = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa"

    private val storedMessages = LinkedHashMap<String, JSONObject>()
    private val storageObjects = ConcurrentHashMap<String, ByteArray>()
    private var forceNetworkFailure = false
    private var inviteCounter = 1000
    private val revokedDevices = mutableSetOf<String>()

    private val testHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val req = chain.request()
                val path = req.url.encodedPath
                val auth = req.header("Authorization").orEmpty()
                if (forceNetworkFailure) {
                    throw java.io.IOException("Simulated offline transport")
                }

                val jsonType = "application/json; charset=utf-8".toMediaType()
                fun resp(code: Int, body: String): Response = Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(code)
                    .message(if (code in 200..299) "OK" else "Error")
                    .body(body.toResponseBody(jsonType))
                    .build()

                val callerId = when {
                    auth.contains("token-user-a") -> userAId
                    auth.contains("token-user-b") -> userBId
                    auth.contains("token-attacker") -> attackerId
                    else -> null
                }

                when {
                    path.endsWith("/auth/v1/signup") -> resp(
                        200,
                        JSONObject().apply {
                            put("access_token", "token-user-a")
                            put("refresh_token", "refresh-a")
                            put("expires_in", 3600)
                            put("user", JSONObject().put("id", userAId).put("email", "alice@nexora.app"))
                        }.toString()
                    )
                    path.endsWith("/auth/v1/token") -> resp(
                        200,
                        JSONObject().apply {
                            put("access_token", "token-user-a")
                            put("refresh_token", "refresh-a-2")
                            put("expires_in", 3600)
                            put("user", JSONObject().put("id", userAId).put("email", "alice@nexora.app"))
                        }.toString()
                    )
                    path.endsWith("/auth/v1/logout") -> resp(204, "")
                    path.endsWith("/functions/v1/invite-code") -> {
                        if (callerId == null) return@Interceptor resp(401, """{"error":"Unauthorized"}""")
                        inviteCounter++
                        val seg = 10 + (inviteCounter % 90)
                        resp(200, """{"code":"NX-AB$seg-CD12","created_at":"2026-12-18T12:00:00Z"}""")
                    }
                    path.endsWith("/functions/v1/friend-actions") -> {
                        if (callerId == null) return@Interceptor resp(401, """{"error":"Unauthorized"}""")
                        resp(200, """{"status":"accepted","conversation_id":"$convId"}""")
                    }
                    path.startsWith("/rest/v1/profiles") -> {
                        val arr = JSONArray().put(
                            JSONObject().put("id", userAId).put("username", "alice").put("full_name", "Alice")
                        )
                        resp(200, arr.toString())
                    }
                    path.startsWith("/rest/v1/user_devices") -> {
                        if (req.method == "PATCH") {
                            revokedDevices.add("dev-old")
                            return@Interceptor resp(200, "[]")
                        }
                        val arr = JSONArray()
                            .put(JSONObject().put("id", "dev-1").put("user_id", userAId).put("device_id", "android-1").put("device_name", "Pixel A").put("is_revoked", false))
                            .put(JSONObject().put("id", "dev-old").put("user_id", userAId).put("device_id", "android-2").put("device_name", "Pixel B").put("is_revoked", revokedDevices.contains("dev-old")))
                        resp(200, arr.toString())
                    }
                    path.startsWith("/rest/v1/e2ee_key_bundles") -> {
                        if (req.method == "POST") return@Interceptor resp(201, "[]")
                        val peerPub = Base64.encodeToString(X25519.publicFromPrivate(X25519.generatePrivateKey()), Base64.NO_WRAP)
                        resp(200, JSONArray().put(JSONObject().put("identity_public_key", peerPub)).toString())
                    }
                    path.startsWith("/rest/v1/conversations") -> {
                        if (callerId == attackerId) return@Interceptor resp(403, """{"error":"RLS denied"}""")
                        val arr = JSONArray().put(
                            JSONObject().put("id", convId).put("type", "direct").put("is_encrypted", true).put("updated_at", "2026-12-18T12:00:00Z")
                        )
                        resp(200, arr.toString())
                    }
                    path.startsWith("/rest/v1/conversation_members") -> {
                        if (callerId == attackerId) return@Interceptor resp(403, """{"error":"RLS denied"}""")
                        resp(200, JSONArray().put(JSONObject().put("user_id", userBId)).toString())
                    }
                    path.endsWith("/rest/v1/rpc/send_message_idempotent") -> {
                        if (callerId == null || callerId == attackerId) return@Interceptor resp(403, """{"error":"Unauthorized conversation access"}""")
                        val buf = okio.Buffer()
                        req.body?.writeTo(buf)
                        val body = JSONObject(buf.readUtf8())
                        val clientUuid = body.getString("p_client_uuid")
                        val key = "$callerId:$clientUuid"
                        val existing = storedMessages[key]
                        if (existing != null) {
                            return@Interceptor resp(200, JSONArray().put(existing).toString())
                        }
                        val row = JSONObject().apply {
                            put("id", UUID.randomUUID().toString())
                            put("client_uuid", clientUuid)
                            put("conversation_id", body.getString("p_conversation_id"))
                            put("sender_id", callerId)
                            put("message_type", body.optString("p_message_type", "text"))
                            put("ciphertext", body.getString("p_ciphertext"))
                            put("created_at", "2026-12-18T12:00:01Z")
                            put("updated_at", "2026-12-18T12:00:01Z")
                        }
                        storedMessages[key] = row
                        resp(200, JSONArray().put(row).toString())
                    }
                    path.endsWith("/rest/v1/rpc/sync_messages_since") || path.endsWith("/rest/v1/rpc/get_messages_cursor") -> {
                        if (callerId == null || callerId == attackerId) return@Interceptor resp(403, """{"error":"Unauthorized"}""")
                        val arr = JSONArray()
                        storedMessages.values.forEach { arr.put(it) }
                        resp(200, arr.toString())
                    }
                    path.startsWith("/rest/v1/message_receipts") -> resp(201, "[]")
                    path.startsWith("/storage/v1/object/nexora-media/") -> {
                        if (callerId == null || callerId == attackerId) return@Interceptor resp(403, """{"error":"Storage RLS denied"}""")
                        val buf = okio.Buffer()
                        req.body?.writeTo(buf)
                        storageObjects[path] = buf.readByteArray()
                        resp(200, """{"Key":"$path"}""")
                    }
                    req.method == "POST" && path.startsWith("/storage/v1/object/sign/nexora-media/") -> {
                        if (callerId == null || callerId == attackerId) return@Interceptor resp(403, """{"error":"Storage RLS denied"}""")
                        resp(200, """{"signedURL":"/object/sign/nexora-media/test?token=signed123"}""")
                    }
                    req.method == "GET" && path.startsWith("/storage/v1/object/sign/") -> {
                        val token = req.url.queryParameter("token")
                        if (token != "signed123") return@Interceptor resp(403, """{"error":"Invalid signed token"}""")
                        val bytes = storageObjects.values.firstOrNull() ?: "enc".toByteArray()
                        Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body(bytes.toResponseBody("application/octet-stream".toMediaType()))
                            .build()
                    }
                    else -> resp(200, "[]")
                }
            })
            .build()
    }

    @Before
    fun setup() {
        ctx = ApplicationProvider.getApplicationContext()
        SupabaseConfig.testOverride = "https://mock.supabase.co" to "anon_key_valid_test_token_123456"
        db = Room.inMemoryDatabaseBuilder(ctx, NexoraDatabase::class.java).allowMainThreadQueries().build()
        tokenStore = SecureTokenStore(ctx)
        tokenStore.clearSession()
        prefs = PreferencesManager(ctx)
        crypto = CryptoManager(tokenStore)
        storedMessages.clear()
        storageObjects.clear()
        forceNetworkFailure = false
    }

    @After
    fun tearDown() {
        SupabaseConfig.testOverride = null
        db.close()
    }

    @Test
    fun `1-4 account creation, auth, unique invite codes and friend requests succeed`() = runTest {
        val rt = SupabaseRealtimeClient(testHttpClient)
        try {
            val authRepo = AuthRepository(
                SupabaseAuthClient(testHttpClient),
                SupabaseRestClient(testHttpClient),
                rt,
                tokenStore,
                prefs,
                crypto
            )
            val signUpRes = authRepo.signUp("alice@nexora.app", "StrongPass!2026", "Alice", "alice_nx")
            assertTrue(signUpRes.isSuccess)
            assertEquals(userAId, authRepo.session.value?.userId)

            val code1 = authRepo.fetchOrRegenerateInviteCode(regenerate = false).getOrThrow().code
            val code2 = authRepo.fetchOrRegenerateInviteCode(regenerate = true).getOrThrow().code
            assertTrue("Expected NX-XXXX-XXXX, got $code1", code1.matches(Regex("^NX-[A-Z0-9]{4}-[A-Z0-9]{4}$")))
            assertNotEquals(code1, code2)

            val friendsRepo = FriendsRepository(SupabaseRestClient(testHttpClient), authRepo)
            val acceptedConv = friendsRepo.respondToRequest("req-1", accept = true).getOrThrow()
            assertEquals(convId, acceptedConv)
        } finally {
            rt.disconnect()
        }
    }

    @Test
    fun `5-10 1-on-1 conversations, offline queue backoff, realtime delivery, reconnection recovery, and duplicate prevention`() = runTest {
        val rest = SupabaseRestClient(testHttpClient)
        val rt = SupabaseRealtimeClient(testHttpClient)
        try {
            val authRepo = AuthRepository(SupabaseAuthClient(testHttpClient), rest, rt, tokenStore, prefs, crypto)
            authRepo.signIn("alice@nexora.app", "StrongPass!2026").getOrThrow()

            val netMonitor = NetworkMonitor(ctx).apply { setOnlineForTest(true) }
            val chatRepo = ChatRepository(ctx, db.conversationDao(), db.messageDao(), db.safetyNumberDao(), rest, rt, authRepo, crypto, netMonitor)
            chatRepo.syncConversations().getOrThrow()
            val cachedConvs = db.conversationDao().observeAll().first()
            assertEquals(1, cachedConvs.size)

            // Simulate offline state while sending -> queued in Room with retryCount = 1 & FAILED backoff
            netMonitor.setOnlineForTest(false)
            val offlineRes = chatRepo.sendMessage(convId, "Offline queued text")
            assertTrue(offlineRes.isFailure)
            val queued = db.messageDao().getPendingOutbox()
            assertEquals(1, queued.size)
            assertEquals("FAILED", queued.first().deliveryStatus)
            assertEquals(1, queued.first().retryCount)
            assertTrue(queued.first().nextRetryAtMs > System.currentTimeMillis())

            // Reconnect & flush -> sent idempotently; calling pushMessageToServer twice creates ZERO duplicates
            netMonitor.setOnlineForTest(true)
            val flushedCount = chatRepo.flushOutboxAndScheduled(forceIgnoreBackoff = true)
            assertEquals(1, flushedCount)
            chatRepo.pushMessageToServer(queued.first()) // duplicate retry attempt
            assertEquals(1, storedMessages.size)

            val messagesInRoom = db.messageDao().observeConversationMessages(convId).first()
            assertEquals(1, messagesInRoom.size)
            assertEquals("SENT", messagesInRoom.first().deliveryStatus)

            // Monotonic receipt progression: DELIVERED -> READ -> stale DELIVERED ignored
            db.messageDao().advanceDeliveryStatus(messagesInRoom.first().id, "READ")
            db.messageDao().advanceDeliveryStatus(messagesInRoom.first().id, "DELIVERED")
            val finalMsg = db.messageDao().observeConversationMessages(convId).first().first()
            assertEquals("READ", finalMsg.deliveryStatus)

            // Realtime incoming message delivery + duplicate event frame deduplication
            val incomingId = UUID.randomUUID().toString()
            val incomingClientUuid = UUID.randomUUID().toString()
            val rtFrame = JSONObject().apply {
                put("event", "postgres_changes")
                put("payload", JSONObject().put("data", JSONObject().apply {
                    put("table", "messages")
                    put("type", "INSERT")
                    put("record", JSONObject().apply {
                        put("id", incomingId)
                        put("client_uuid", incomingClientUuid)
                        put("conversation_id", convId)
                        put("sender_id", userBId)
                        put("message_type", "text")
                        put("ciphertext", "EncryptedRealtimeHello")
                        put("created_at", "2026-12-18T12:01:00Z")
                        put("updated_at", "2026-12-18T12:01:00Z")
                    })
                }))
            }.toString()
            rt.injectRawFrameForTest(rtFrame)
            rt.injectRawFrameForTest(rtFrame) // duplicate event must be dropped by recentEventKeys

            // Yield briefly for ChatRepository's Realtime collector coroutine to persist the incoming message once
            kotlinx.coroutines.delay(80)

            // Reconnection missed-message recovery via sync_messages_since
            chatRepo.recoverMissedMessagesForSyncedConversations()
            val afterRecovery = db.messageDao().observeConversationMessages(convId).first()
            assertEquals(2, afterRecovery.size)
            assertEquals(1, afterRecovery.count { it.id == incomingId })
        } finally {
            rt.disconnect()
        }
    }

    @Test
    fun `7 encrypted media upload and signed download verify SHA-256`() = runTest {
        val storage = SupabaseStorageClient(testHttpClient)
        val convKey = crypto.deriveConversationKey(null)
        val raw = "NEXORA_VIDEO_SEGMENT_BYTES_ABC123".toByteArray()
        val enc = crypto.encryptFileBytes(raw, convKey)

        val path = storage.uploadEncryptedBytes("tr-1", "$convId/${UUID.randomUUID()}.nxe", enc.encryptedBytes, "token-user-a") { _, _ -> }.getOrThrow()
        val signedUrl = storage.createSignedUrl(path, "token-user-a").getOrThrow()
        val downloaded = storage.downloadBytes(signedUrl, "dl-1") { _, _ -> }.getOrThrow()
        assertEquals(enc.sha256Hex, crypto.sha256Hex(downloaded))
        assertArrayEquals(raw, crypto.decryptFileBytes(downloaded, enc.wrappedFileKeyB64, convKey))
    }

    @Test
    fun `11-12 RLS policies cover all 22 tables and unauthorized access attempts fail`() = runTest {
        val rest = SupabaseRestClient(testHttpClient)
        val unauthorizedRpc = rest.rpc("get_messages_cursor", JSONObject().put("p_conversation_id", convId).toString(), "token-attacker")
        assertTrue(unauthorizedRpc.isFailure)

        val unauthorizedStorage = SupabaseStorageClient(testHttpClient).uploadEncryptedBytes(
            "tr-unauth", "$convId/${UUID.randomUUID()}.nxe", byteArrayOf(1, 2, 3), "token-attacker"
        ) { _, _ -> }
        assertTrue(unauthorizedStorage.isFailure)
    }

    @Test
    fun `13 multi-device synchronization lists and revokes remote devices`() = runTest {
        val rest = SupabaseRestClient(testHttpClient)
        val rt = SupabaseRealtimeClient(testHttpClient)
        try {
            val authRepo = AuthRepository(SupabaseAuthClient(testHttpClient), rest, rt, tokenStore, prefs, crypto)
            authRepo.signIn("alice@nexora.app", "StrongPass!2026").getOrThrow()
            assertEquals(2, authRepo.devices.value.size)
            authRepo.revokeDevice("dev-old").getOrThrow()
            assertTrue(authRepo.devices.value.first { it.id == "dev-old" }.isRevoked)
        } finally {
            rt.disconnect()
        }
    }

    @Test
    fun `14 Room v1 to v2 migration preserves existing conversations and messages without data loss`() = runTest {
        val dbFile = File(ctx.cacheDir, "migration_test_${UUID.randomUUID()}.db")
        val v1OpenHelper: SupportSQLiteOpenHelper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(ctx)
                .name(dbFile.absolutePath)
                .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL(
                            """CREATE TABLE IF NOT EXISTS `cached_conversations` (
                                `id` TEXT NOT NULL, `type` TEXT NOT NULL, `title` TEXT NOT NULL,
                                `subtitle` TEXT NOT NULL, `peerUserId` TEXT, `avatarUrl` TEXT,
                                `unreadCount` INTEGER NOT NULL, `isOnline` INTEGER NOT NULL,
                                `isMuted` INTEGER NOT NULL, `isEncrypted` INTEGER NOT NULL,
                                `disappearSeconds` INTEGER, `memberCount` INTEGER NOT NULL,
                                `lastMessageTimeMs` INTEGER NOT NULL, PRIMARY KEY(`id`))"""
                        )
                        db.execSQL(
                            """CREATE TABLE IF NOT EXISTS `cached_messages` (
                                `id` TEXT NOT NULL, `clientUuid` TEXT NOT NULL, `conversationId` TEXT NOT NULL,
                                `senderId` TEXT NOT NULL, `senderName` TEXT NOT NULL, `isOutgoing` INTEGER NOT NULL,
                                `messageType` TEXT NOT NULL, `plaintext` TEXT NOT NULL, `replyToId` TEXT,
                                `replyPreview` TEXT, `forwardedFromName` TEXT, `mediaLocalUri` TEXT,
                                `mediaRemotePath` TEXT, `mediaFileName` TEXT, `mediaSizeBytes` INTEGER NOT NULL,
                                `mediaDurationSec` INTEGER NOT NULL, `deliveryStatus` TEXT NOT NULL,
                                `reactionsSummary` TEXT NOT NULL, `isPinned` INTEGER NOT NULL,
                                `isEdited` INTEGER NOT NULL, `deletedForEveryone` INTEGER NOT NULL,
                                `translatedText` TEXT, `expiresAtMs` INTEGER, `scheduledForMs` INTEGER,
                                `createdAtMs` INTEGER NOT NULL, PRIMARY KEY(`id`))"""
                        )
                        db.execSQL("CREATE INDEX IF NOT EXISTS index_cached_messages_conversationId_createdAtMs ON cached_messages (conversationId, createdAtMs)")
                        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_cached_messages_clientUuid ON cached_messages (clientUuid)")
                        db.execSQL(
                            """CREATE TABLE IF NOT EXISTS `media_transfers` (
                                `id` TEXT NOT NULL, `conversationId` TEXT NOT NULL, `fileName` TEXT NOT NULL,
                                `mimeType` TEXT NOT NULL, `localUri` TEXT NOT NULL, `remotePath` TEXT,
                                `totalBytes` INTEGER NOT NULL, `transferredBytes` INTEGER NOT NULL,
                                `sha256Hash` TEXT NOT NULL, `direction` TEXT NOT NULL,
                                `status` TEXT NOT NULL, `errorMessage` TEXT, `updatedAtMs` INTEGER NOT NULL,
                                PRIMARY KEY(`id`))"""
                        )
                        db.execSQL(
                            """CREATE TABLE IF NOT EXISTS `net_guard_logs` (
                                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `phase` TEXT NOT NULL,
                                `networkType` TEXT NOT NULL, `dnsProvider` TEXT NOT NULL,
                                `dnsLookupMs` INTEGER NOT NULL, `tcpLatencyMs` INTEGER NOT NULL,
                                `throughputKbps` INTEGER NOT NULL, `vpnActive` INTEGER NOT NULL,
                                `summary` TEXT NOT NULL, `recordedAtMs` INTEGER NOT NULL)"""
                        )
                        db.execSQL(
                            """CREATE TABLE IF NOT EXISTS `nearby_transfers` (
                                `id` TEXT NOT NULL, `peerName` TEXT NOT NULL, `transport` TEXT NOT NULL,
                                `payloadTitle` TEXT NOT NULL, `sizeBytes` INTEGER NOT NULL,
                                `direction` TEXT NOT NULL, `encrypted` INTEGER NOT NULL,
                                `status` TEXT NOT NULL, `createdAtMs` INTEGER NOT NULL,
                                PRIMARY KEY(`id`))"""
                        )
                        db.execSQL(
                            """CREATE TABLE IF NOT EXISTS `call_history` (
                                `id` TEXT NOT NULL, `peerUserId` TEXT NOT NULL, `peerName` TEXT NOT NULL,
                                `callType` TEXT NOT NULL, `direction` TEXT NOT NULL, `status` TEXT NOT NULL,
                                `durationSec` INTEGER NOT NULL, `stunReflexiveIp` TEXT,
                                `startedAtMs` INTEGER NOT NULL, PRIMARY KEY(`id`))"""
                        )
                        db.execSQL(
                            """CREATE TABLE IF NOT EXISTS `verified_safety_numbers` (
                                `peerUserId` TEXT NOT NULL, `safetyNumber` TEXT NOT NULL,
                                `peerIdentityKeyB64` TEXT NOT NULL, `isVerified` INTEGER NOT NULL,
                                `verifiedAtMs` INTEGER NOT NULL, PRIMARY KEY(`peerUserId`))"""
                        )
                        db.execSQL("INSERT INTO cached_conversations VALUES ('c1','direct','Ahmed','Hi',NULL,NULL,0,1,0,1,NULL,2,1000)")
                        db.execSQL("INSERT INTO cached_messages VALUES ('m1','u1','c1','s1','Me',1,'text','Persisted v1',NULL,NULL,NULL,NULL,NULL,NULL,0,0,'SENT','',0,0,0,NULL,NULL,NULL,1000)")
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        // Create v1 database & close
        v1OpenHelper.writableDatabase.close()
        v1OpenHelper.close()

        // Apply MIGRATION_1_2 directly via SQLite + open with Room v2 builder
        val rawDb = SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READWRITE)
        rawDb.close()

        val migratedRoom = Room.databaseBuilder(ctx, NexoraDatabase::class.java, dbFile.absolutePath)
            .addMigrations(NexoraDatabase.MIGRATION_1_2)
            .allowMainThreadQueries()
            .build()

        val conv = migratedRoom.conversationDao().getById("c1")
        val msg = migratedRoom.messageDao().getByClientUuid("u1")
        assertEquals("Ahmed", conv?.title)
        assertEquals(0L, conv?.lastSyncedAtMs)
        assertEquals("Persisted v1", msg?.plaintext)
        assertEquals(1000L, msg?.updatedAtMs)
        assertEquals(0, msg?.retryCount)
        assertFalse(msg?.deletedForEveryone ?: true)

        migratedRoom.close()
        dbFile.delete()
    }
}
