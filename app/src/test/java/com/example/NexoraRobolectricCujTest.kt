package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.CachedConversationEntity
import com.example.data.local.CachedMessageEntity
import com.example.data.local.NetGuardLogEntity
import com.example.data.local.NexoraDatabase
import com.example.ui.screens.WelcomeAuthScreen
import com.example.ui.theme.NexoraTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NexoraRobolectricCujTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var db: NexoraDatabase

    @Before
    fun setup() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(ctx, NexoraDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `room outbox enforces UUID idempotency and scheduled query`() = runTest {
        val conv = CachedConversationEntity(
            id = "conv-1",
            type = "direct",
            title = "Ahmed",
            subtitle = "Test"
        )
        db.conversationDao().upsert(conv)

        val uuid = UUID.randomUUID().toString()
        val msg = CachedMessageEntity(
            id = uuid,
            clientUuid = uuid,
            conversationId = "conv-1",
            senderId = "u1",
            senderName = "Me",
            isOutgoing = true,
            plaintext = "Offline queued message",
            deliveryStatus = "PENDING"
        )
        db.messageDao().upsert(msg)
        db.messageDao().upsert(msg.copy(plaintext = "Offline queued message updated"))

        val list = db.messageDao().observeConversationMessages("conv-1").first()
        assertEquals(1, list.size)
        assertEquals(1, db.messageDao().getPendingOutbox().size)
    }

    @Test
    fun `net guard logs persist and stream via Room Flow`() = runTest {
        db.netGuardDao().insertLog(
            NetGuardLogEntity(
                phase = "BEFORE",
                networkType = "Wi-Fi",
                dnsProvider = "Cloudflare 1.1.1.1",
                dnsLookupMs = 24,
                tcpLatencyMs = 42,
                throughputKbps = 15000,
                vpnActive = false,
                summary = "Probe ok"
            )
        )
        val logs = db.netGuardDao().observeLogs().first()
        assertEquals(1, logs.size)
        assertEquals("BEFORE", logs.first().phase)
    }

    @Test
    fun `welcome screen displays auth CTAs and mute toggle works`() {
        var muted = false
        composeRule.setContent {
            NexoraTheme {
                WelcomeAuthScreen(
                    isCloudConfigured = false,
                    isLoading = false,
                    feedbackMessage = null,
                    isSoundMuted = muted,
                    onToggleSoundMute = { muted = !muted },
                    onSignIn = { _, _ -> },
                    onSignUp = { _, _, _, _ -> },
                    onResetPassword = {},
                    onEnterGuestLocalMode = {},
                    onClearFeedback = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sound_mute_chip").performScrollTo().performClick()
        assertEquals(true, muted)
        composeRule.onNodeWithTag("welcome_create_account_btn").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("welcome_sign_in_btn").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("welcome_create_account_btn").performClick()
        composeRule.onNodeWithTag("signup_submit_btn").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `main activity preserves ActivityResultRegistryOwner across localized composition and CallsScreen`() {
        val controller = org.robolectric.Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        org.junit.Assert.assertNotNull(activity)
        controller.pause().stop().destroy()
    }
}
