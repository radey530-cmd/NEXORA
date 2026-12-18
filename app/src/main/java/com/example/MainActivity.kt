package com.example

import android.content.Context
import android.content.ContextWrapper
import android.content.res.AssetManager
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.navigation.NexoraNavHost
import com.example.ui.theme.NexoraTheme
import com.example.ui.viewmodel.AuthFriendsViewModel
import com.example.ui.viewmodel.ChatMediaViewModel
import com.example.ui.viewmodel.SystemToolsViewModel
import java.util.Locale

class MainActivity : ComponentActivity() {

    private val appContainer by lazy { (application as NexoraApplication).container }

    private val authVm: AuthFriendsViewModel by viewModels {
        AuthFriendsViewModel.Factory(
            appContainer.authRepository,
            appContainer.friendsRepository,
            appContainer.preferencesManager
        )
    }

    private val chatVm: ChatMediaViewModel by viewModels {
        ChatMediaViewModel.Factory(
            appContainer.chatRepository,
            appContainer.mediaRepository,
            appContainer.database.messageDao(),
            appContainer.cryptoManager,
            appContainer.realtimeClient
        )
    }

    private val toolsVm: SystemToolsViewModel by viewModels {
        SystemToolsViewModel.Factory(
            applicationContext,
            appContainer.nearbyManager,
            appContainer.callManager,
            appContainer.netGuardDnsProvider,
            appContainer.database.netGuardDao(),
            appContainer.preferencesManager,
            appContainer.shizukuManager
        )
    }

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val prefs by authVm.preferences.collectAsStateWithLifecycle()
            val widthSizeClass = calculateWindowSizeClass(this).widthSizeClass

            val localizedPair = remember(prefs.languageCode) {
                createLocalizedContextPair(this, prefs.languageCode)
            }
            SideEffect {
                Locale.setDefault(Locale.forLanguageTag(prefs.languageCode))
            }
            val layoutDirection = if (prefs.languageCode == "ar") LayoutDirection.Rtl else LayoutDirection.Ltr

            CompositionLocalProvider(
                LocalContext provides localizedPair.first,
                LocalConfiguration provides localizedPair.second,
                LocalLayoutDirection provides layoutDirection,
                LocalActivityResultRegistryOwner provides this,
                LocalOnBackPressedDispatcherOwner provides this
            ) {
                NexoraTheme(themeMode = prefs.themeMode) {
                    NexoraNavHost(
                        widthSizeClass = widthSizeClass,
                        authVm = authVm,
                        chatVm = chatVm,
                        toolsVm = toolsVm
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        appContainer.shizukuManager.evaluateAndBind()
        toolsVm.refreshNetworkSnapshot()
    }

    override fun onDestroy() {
        super.onDestroy()
        appContainer.shizukuManager.unregisterListeners()
    }

    private fun createLocalizedContextPair(baseActivity: Context, langCode: String): Pair<Context, Configuration> {
        val locale = Locale.forLanguageTag(langCode)
        val config = Configuration(baseActivity.resources.configuration)
        config.setLocale(locale)
        config.setLayoutDirection(locale)
        val localizedConfigContext = baseActivity.createConfigurationContext(config)
        val wrappedActivityContext = object : ContextWrapper(baseActivity) {
            override fun getResources(): Resources = localizedConfigContext.resources
            override fun getAssets(): AssetManager = localizedConfigContext.assets
        }
        return wrappedActivityContext to config
    }
}
