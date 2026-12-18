package com.example.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.R
import com.example.calls.CallPhase
import com.example.ui.screens.AddFriendScreen
import com.example.ui.screens.CallsScreen
import com.example.ui.screens.ChatRoomScreen
import com.example.ui.screens.ChatsListScreen
import com.example.ui.screens.GroupsChannelsScreen
import com.example.ui.screens.MediaPickerScreen
import com.example.ui.screens.NetGuardShizukuScreen
import com.example.ui.screens.NexoraAirScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.TransferManagerScreen
import com.example.ui.screens.WelcomeAuthScreen
import com.example.ui.theme.NexoraEmeraldNeon
import com.example.ui.theme.NexoraEmeraldPrimary
import com.example.ui.viewmodel.AuthFriendsViewModel
import com.example.ui.viewmodel.ChatMediaViewModel
import com.example.ui.viewmodel.SystemToolsViewModel

@Composable
fun NexoraNavHost(
    widthSizeClass: WindowWidthSizeClass,
    authVm: AuthFriendsViewModel,
    chatVm: ChatMediaViewModel,
    toolsVm: SystemToolsViewModel
) {
    val navController = rememberNavController()
    val session by authVm.session.collectAsStateWithLifecycle()
    val guestLocal by authVm.guestLocalMode.collectAsStateWithLifecycle()
    val prefs by authVm.preferences.collectAsStateWithLifecycle()
    val activeCall by toolsVm.activeCall.collectAsStateWithLifecycle()

    val isAuthenticatedOrLocal = session != null || guestLocal

    LaunchedEffect(isAuthenticatedOrLocal) {
        val current = navController.currentDestination
        if (isAuthenticatedOrLocal) {
            chatVm.refreshConversations()
            if (current == null || current.hasRoute<WelcomeAuthRoute>()) {
                navController.navigate(ChatsListRoute) {
                    popUpTo(0) { inclusive = true }
                }
            }
        } else {
            if (current != null && !current.hasRoute<WelcomeAuthRoute>()) {
                navController.navigate(WelcomeAuthRoute) {
                    popUpTo(0) { inclusive = true }
                }
            }
        }
    }

    LaunchedEffect(activeCall.phase) {
        if (activeCall.phase == CallPhase.RINGING_INCOMING || activeCall.phase == CallPhase.ACTIVE || activeCall.phase == CallPhase.RINGING_OUTGOING) {
            navController.navigate(CallsRoute) { launchSingleTop = true }
        }
    }

    val backStack by navController.currentBackStackEntryAsState()
    val currentDest = backStack?.destination
    val showPrimaryNav = isAuthenticatedOrLocal && (
        currentDest?.hasRoute<ChatsListRoute>() == true ||
            currentDest?.hasRoute<CallsRoute>() == true ||
            currentDest?.hasRoute<GroupsChannelsRoute>() == true ||
            currentDest?.hasRoute<ProfileRoute>() == true
        )
    val useRail = showPrimaryNav && widthSizeClass != WindowWidthSizeClass.Compact

    val navItems = listOf(
        Triple(ChatsListRoute, R.string.nav_chats, Icons.AutoMirrored.Rounded.Chat),
        Triple(CallsRoute, R.string.nav_calls, Icons.Rounded.Call),
        Triple(GroupsChannelsRoute, R.string.nav_groups, Icons.Rounded.Group),
        Triple(ProfileRoute, R.string.nav_more, Icons.Rounded.GridView)
    )

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (showPrimaryNav && !useRail) {
                NavigationBar(
                    windowInsets = WindowInsets.navigationBars,
                    containerColor = MaterialTheme.colorScheme.surface
                ) {
                    navItems.forEach { (route, labelRes, icon) ->
                        val selected = when (route) {
                            is ChatsListRoute -> currentDest.hasRoute<ChatsListRoute>()
                            is CallsRoute -> currentDest.hasRoute<CallsRoute>()
                            is GroupsChannelsRoute -> currentDest.hasRoute<GroupsChannelsRoute>()
                            is ProfileRoute -> currentDest.hasRoute<ProfileRoute>()
                            else -> false
                        }
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(route) {
                                    popUpTo(ChatsListRoute) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(icon, contentDescription = stringResource(labelRes)) },
                            label = { Text(stringResource(labelRes)) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = NexoraEmeraldNeon,
                                selectedTextColor = NexoraEmeraldNeon,
                                indicatorColor = NexoraEmeraldPrimary.copy(alpha = 0.2f)
                            ),
                            modifier = Modifier.testTag("bottom_nav_${route::class.simpleName}")
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            if (useRail) {
                NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                    navItems.forEach { (route, labelRes, icon) ->
                        val selected = when (route) {
                            is ChatsListRoute -> currentDest.hasRoute<ChatsListRoute>()
                            is CallsRoute -> currentDest.hasRoute<CallsRoute>()
                            is GroupsChannelsRoute -> currentDest.hasRoute<GroupsChannelsRoute>()
                            is ProfileRoute -> currentDest.hasRoute<ProfileRoute>()
                            else -> false
                        }
                        NavigationRailItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(route) {
                                    popUpTo(ChatsListRoute) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(icon, contentDescription = stringResource(labelRes)) },
                            label = { Text(stringResource(labelRes)) }
                        )
                    }
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                NavHost(
                    navController = navController,
                    startDestination = if (isAuthenticatedOrLocal) ChatsListRoute else WelcomeAuthRoute
                ) {
                    composable<WelcomeAuthRoute> {
                        val loading by authVm.authLoading.collectAsStateWithLifecycle()
                        val msg by authVm.feedbackMessage.collectAsStateWithLifecycle()
                        WelcomeAuthScreen(
                            isCloudConfigured = authVm.isCloudConfigured,
                            isLoading = loading,
                            feedbackMessage = msg,
                            isSoundMuted = prefs.isSoundMuted,
                            onToggleSoundMute = authVm::toggleSoundMute,
                            onSignIn = authVm::signIn,
                            onSignUp = authVm::signUp,
                            onResetPassword = authVm::sendPasswordReset,
                            onEnterGuestLocalMode = authVm::enterGuestLocalMode,
                            onClearFeedback = authVm::clearFeedback
                        )
                    }

                    composable<ChatsListRoute> {
                        val convs by chatVm.filteredConversations.collectAsStateWithLifecycle()
                        val filter by chatVm.filter.collectAsStateWithLifecycle()
                        val query by chatVm.searchQuery.collectAsStateWithLifecycle()
                        val rtConn by chatVm.realtimeConnected.collectAsStateWithLifecycle()
                        ChatsListScreen(
                            conversations = convs,
                            activeFilter = filter,
                            searchQuery = query,
                            realtimeConnected = rtConn,
                            isGuestLocalMode = guestLocal,
                            isSoundMuted = prefs.isSoundMuted,
                            onToggleSoundMute = authVm::toggleSoundMute,
                            onFilterChange = chatVm::setFilter,
                            onSearchChange = chatVm::setSearchQuery,
                            onOpenConversation = { id, title, peerId ->
                                chatVm.openConversation(id)
                                navController.navigate(ChatRoomRoute(id, title, peerId))
                            },
                            onOpenAddFriend = { navController.navigate(AddFriendRoute) },
                            onOpenNearbyAir = { navController.navigate(NexoraAirRoute) },
                            onOpenTransfers = { navController.navigate(TransferManagerRoute) }
                        )
                    }

                    composable<ChatRoomRoute> { entry ->
                        val route = entry.toRoute<ChatRoomRoute>()
                        val msgs by chatVm.observeMessages(route.conversationId).collectAsStateWithLifecycle(emptyList())
                        val typingMap by chatVm.typingUsers.collectAsStateWithLifecycle()
                        val safety by chatVm.activeSafetyNumber.collectAsStateWithLifecycle()
                        ChatRoomScreen(
                            conversationId = route.conversationId,
                            title = route.title,
                            peerUserId = route.peerUserId,
                            messages = msgs,
                            isPeerTyping = typingMap[route.conversationId] == true,
                            safetyNumber = safety,
                            isSoundMuted = prefs.isSoundMuted,
                            onToggleSoundMute = authVm::toggleSoundMute,
                            onBack = { navController.popBackStack() },
                            onSendMessage = { txt, rId, rPrev, dis, sched ->
                                chatVm.sendMessage(route.conversationId, txt, rId, rPrev, dis, sched)
                            },
                            onSendPoll = { q, opts -> chatVm.sendPoll(route.conversationId, q, opts) },
                            onEditMessage = { mId, txt -> chatVm.editMessage(mId, route.conversationId, txt) },
                            onDeleteMessage = chatVm::deleteMessage,
                            onTogglePin = chatVm::togglePin,
                            onReact = chatVm::react,
                            onTyping = { rec -> chatVm.notifyTyping(route.conversationId, rec) },
                            onOpenMediaPicker = { navController.navigate(MediaPickerRoute(route.conversationId)) },
                            onStartAudioCall = {
                                if (route.peerUserId != null) {
                                    toolsVm.startCall(route.peerUserId, route.title, false)
                                    navController.navigate(CallsRoute)
                                }
                            },
                            onStartVideoCall = {
                                if (route.peerUserId != null) {
                                    toolsVm.startCall(route.peerUserId, route.title, true)
                                    navController.navigate(CallsRoute)
                                }
                            },
                            onLoadSafetyNumber = {
                                route.peerUserId?.let { chatVm.loadSafetyNumber(it) }
                            },
                            onVerifySafetyNumber = {
                                route.peerUserId?.let { chatVm.verifySafetyNumber(it) }
                            },
                            onLoadOlderMessages = { oldestMs, oldestId ->
                                chatVm.loadOlderMessages(route.conversationId, oldestMs, oldestId)
                            }
                        )
                    }

                    composable<AddFriendRoute> {
                        val inv by authVm.inviteCode.collectAsStateWithLifecycle()
                        val searched by authVm.searchedProfile.collectAsStateWithLifecycle()
                        val incoming by authVm.incomingRequests.collectAsStateWithLifecycle()
                        val outgoing by authVm.outgoingRequests.collectAsStateWithLifecycle()
                        val friends by authVm.friends.collectAsStateWithLifecycle()
                        val fb by authVm.feedbackMessage.collectAsStateWithLifecycle()
                        AddFriendScreen(
                            myInviteCode = inv?.code,
                            searchedProfile = searched,
                            incomingRequests = incoming,
                            outgoingRequests = outgoing,
                            friends = friends,
                            feedbackMessage = fb,
                            isSoundMuted = prefs.isSoundMuted,
                            onToggleSoundMute = authVm::toggleSoundMute,
                            onBack = { navController.popBackStack() },
                            onLookupCode = authVm::lookupFriendCode,
                            onSendRequest = authVm::sendFriendRequest,
                            onRegenerateCode = authVm::regenerateInviteCode,
                            onRespondRequest = authVm::respondRequest,
                            onCancelOutgoing = authVm::cancelOutgoing,
                            onRemoveFriend = authVm::removeFriend,
                            onBlockUser = authVm::blockUser,
                            onReportUser = authVm::reportUser
                        )
                    }

                    composable<ProfileRoute> {
                        val prof by authVm.profile.collectAsStateWithLifecycle()
                        val inv by authVm.inviteCode.collectAsStateWithLifecycle()
                        val devs by authVm.devices.collectAsStateWithLifecycle()
                        ProfileScreen(
                            profile = prof,
                            inviteCode = inv?.code,
                            devices = devs,
                            isGuestLocalMode = guestLocal,
                            isSoundMuted = prefs.isSoundMuted,
                            onToggleSoundMute = authVm::toggleSoundMute,
                            onUpdateProfile = authVm::updateProfile,
                            onRevokeDevice = authVm::revokeDevice,
                            onOpenSettings = { navController.navigate(SettingsRoute) },
                            onOpenNetGuardShizuku = { navController.navigate(NetGuardShizukuRoute) },
                            onSignOut = {
                                if (guestLocal) authVm.exitGuestLocalMode() else authVm.signOut()
                            }
                        )
                    }

                    composable<CallsRoute> {
                        val history by toolsVm.callHistory.collectAsStateWithLifecycle()
                        val friends by authVm.friends.collectAsStateWithLifecycle()
                        CallsScreen(
                            activeCall = activeCall,
                            callHistory = history,
                            friends = friends,
                            isSoundMuted = prefs.isSoundMuted,
                            onToggleSoundMute = authVm::toggleSoundMute,
                            onStartCall = toolsVm::startCall,
                            onAcceptCall = toolsVm::acceptCall,
                            onHangUp = toolsVm::hangUpCall,
                            onToggleMute = toolsVm::toggleCallMute,
                            onToggleSpeaker = toolsVm::toggleCallSpeaker,
                            onToggleCamera = toolsVm::toggleCallCamera,
                            onResetCall = toolsVm::resetCall
                        )
                    }

                    composable<MediaPickerRoute> { entry ->
                        val route = entry.toRoute<MediaPickerRoute>()
                        MediaPickerScreen(
                            conversationId = route.conversationId,
                            isSoundMuted = prefs.isSoundMuted,
                            onToggleSoundMute = authVm::toggleSoundMute,
                            onBack = { navController.popBackStack() },
                            onSendSelected = { uris, msgType ->
                                chatVm.sendSelectedMedia(route.conversationId, uris, msgType)
                                navController.navigate(TransferManagerRoute)
                            }
                        )
                    }

                    composable<GroupsChannelsRoute> {
                        val groups by chatVm.groupsAndChannels.collectAsStateWithLifecycle()
                        GroupsChannelsScreen(
                            items = groups,
                            isSoundMuted = prefs.isSoundMuted,
                            onToggleSoundMute = authVm::toggleSoundMute,
                            onCreateGroupOrChannel = chatVm::createGroupOrChannel,
                            onOpenConversation = { id, name ->
                                chatVm.openConversation(id)
                                navController.navigate(ChatRoomRoute(id, name, null))
                            }
                        )
                    }

                    composable<SettingsRoute> {
                        SettingsScreen(
                            preferences = prefs,
                            isSoundMuted = prefs.isSoundMuted,
                            onToggleSoundMute = authVm::toggleSoundMute,
                            onBack = { navController.popBackStack() },
                            onSetThemeMode = authVm::setThemeMode,
                            onSetLanguage = authVm::setLanguage,
                            onSetDataSaver = authVm::setDataSaver,
                            onSetReadReceipts = authVm::setReadReceipts,
                            onSetSmartDnd = authVm::setSmartDnd,
                            onExportBackup = chatVm::exportEncryptedBackup,
                            onOpenNetGuardShizuku = { navController.navigate(NetGuardShizukuRoute) }
                        )
                    }

                    composable<NexoraAirRoute> {
                        val peers by toolsVm.nearbyPeers.collectAsStateWithLifecycle()
                        val scanning by toolsVm.nearbyScanning.collectAsStateWithLifecycle()
                        val status by toolsVm.nearbyStatus.collectAsStateWithLifecycle()
                        val msgs by toolsVm.nearbyMessages.collectAsStateWithLifecycle()
                        val hist by toolsVm.nearbyHistory.collectAsStateWithLifecycle()
                        NexoraAirScreen(
                            peers = peers,
                            isScanning = scanning,
                            statusMessage = status,
                            incomingMessages = msgs,
                            transferHistory = hist,
                            bluetoothReady = toolsVm.isBluetoothReady(),
                            wifiDirectReady = toolsVm.isWifiDirectReady(),
                            isSoundMuted = prefs.isSoundMuted,
                            onToggleSoundMute = authVm::toggleSoundMute,
                            onBack = { navController.popBackStack() },
                            onStartNearby = toolsVm::startNearby,
                            onStopNearby = toolsVm::stopNearby,
                            onRequestPair = toolsVm::requestNearbyPair,
                            onApprovePair = toolsVm::approveNearbyPair,
                            onRejectPair = toolsVm::rejectNearbyPair,
                            onSendOfflineText = toolsVm::sendNearbyMessage
                        )
                    }

                    composable<TransferManagerRoute> {
                        val transfers by chatVm.transfers.collectAsStateWithLifecycle()
                        TransferManagerScreen(
                            transfers = transfers,
                            isSoundMuted = prefs.isSoundMuted,
                            onToggleSoundMute = authVm::toggleSoundMute,
                            onBack = { navController.popBackStack() },
                            onCancelTransfer = chatVm::cancelTransfer,
                            onRemoveTransfer = chatVm::removeTransfer
                        )
                    }

                    composable<NetGuardShizukuRoute> {
                        val snap by toolsVm.liveSnapshot.collectAsStateWithLifecycle()
                        val vpn by toolsVm.vpnRunning.collectAsStateWithLifecycle()
                        val qCount by toolsVm.queriesProtected.collectAsStateWithLifecycle()
                        val diagRunning by toolsVm.diagnosticRunning.collectAsStateWithLifecycle()
                        val logs by toolsVm.netGuardLogs.collectAsStateWithLifecycle()
                        val sState by toolsVm.shizukuState.collectAsStateWithLifecycle()
                        val sSelf by toolsVm.shizukuSelfCheck.collectAsStateWithLifecycle()
                        val sProof by toolsVm.shizukuProofs.collectAsStateWithLifecycle()
                        NetGuardShizukuScreen(
                            snapshot = snap,
                            selectedDoh = prefs.dohProvider,
                            vpnRunning = vpn,
                            queriesProtected = qCount,
                            diagnosticRunning = diagRunning,
                            netGuardLogs = logs,
                            shizukuState = sState,
                            shizukuSelfCheck = sSelf,
                            shizukuProofs = sProof,
                            isSoundMuted = prefs.isSoundMuted,
                            onToggleSoundMute = authVm::toggleSoundMute,
                            onBack = { navController.popBackStack() },
                            onRefreshNetwork = toolsVm::refreshNetworkSnapshot,
                            onSelectDoh = toolsVm::setDohProvider,
                            onRunDiagnostic = toolsVm::runNetGuardDiagnostic,
                            onStartVpn = { toolsVm.startNetGuardVpn(prefs.dohProvider) },
                            onStopVpn = toolsVm::stopNetGuardVpn,
                            onRefreshShizuku = toolsVm::refreshShizuku,
                            onRequestShizukuPerm = toolsVm::requestShizukuPermission,
                            onApplyShizukuOpt = toolsVm::applyShizukuDeliveryOpt,
                            onRunShizukuNetDiag = toolsVm::runShizukuNetDiag
                        )
                    }
                }
            }
        }
    }
}
