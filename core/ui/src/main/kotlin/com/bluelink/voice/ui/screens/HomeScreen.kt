package com.bluelink.voice.ui.screens

import android.app.Activity
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.BluetoothDisabled
import androidx.compose.material.icons.filled.BluetoothSearching
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bluelink.voice.core.ui.R
import com.bluelink.voice.chat.ChatContactSummary
import com.bluelink.voice.chat.ChatScreen
import com.bluelink.voice.chat.ChatViewModel
import com.bluelink.voice.chat.ChatViewModelFactory
import com.bluelink.voice.common.BlueLinkAppProvider
import com.bluelink.voice.common.BluetoothConnectionState
import com.bluelink.voice.common.BluetoothDeviceModel
import com.bluelink.voice.common.CallState
import com.bluelink.voice.find.FindScreen
import com.bluelink.voice.permissions.PermissionManager
import com.bluelink.voice.ui.components.ChatContactRow
import com.bluelink.voice.ui.components.ContactAvatar
import com.bluelink.voice.ui.components.DeviceItem
import com.bluelink.voice.ui.components.ModernIconBadge
import com.bluelink.voice.ui.components.ModernSectionHeader
import com.bluelink.voice.ui.components.ModernSurfaceCard
import com.bluelink.voice.ui.theme.BlueLinkAmber
import com.bluelink.voice.ui.LocalProUiHost
import com.bluelink.voice.ui.theme.BlueLinkCyan
import com.bluelink.voice.ui.theme.BlueLinkEmerald
import com.bluelink.voice.ui.theme.BlueLinkWhatsAppGreen
import com.bluelink.voice.ui.viewmodel.VoiceCallViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: VoiceCallViewModel,
    onRequestPermissions: () -> Unit,
    requestedTab: Int? = null,
    onConsumeRequestedTab: () -> Unit = {},
    openChatRequested: Boolean = false,
    onConsumeOpenChat: () -> Unit = {},
    activeCallState: CallState.InCall? = null,
    onReturnToActiveCall: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val coroutineScope = rememberCoroutineScope()
    val app = context.applicationContext as BlueLinkAppProvider
    val chatViewModel: ChatViewModel = viewModel(factory = ChatViewModelFactory(app))

    val connectionState by viewModel.connectionState.collectAsStateWithLifecycle()
    val securityDashboard by viewModel.securityDashboard.collectAsStateWithLifecycle()
    val contacts by chatViewModel.contacts.collectAsStateWithLifecycle()
    val totalUnreadChat by chatViewModel.totalUnreadCount.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var selectedTab by remember { mutableIntStateOf(0) }
    var showChatOverlay by remember { mutableStateOf(false) }
    var showProHubOverlay by remember { mutableStateOf(false) }
    var showProAccountOverlay by remember { mutableStateOf(false) }
    var proHubInitialSection by remember { mutableIntStateOf(0) }

    val openContactChat: (BluetoothDeviceModel) -> Unit = { device ->
        chatViewModel.selectPeer(device)
        showChatOverlay = true
    }

    val openPrimaryChatOrContacts: () -> Unit = {
        val connected = (connectionState as? BluetoothConnectionState.Connected)?.device
        when {
            connected != null -> openContactChat(connected)
            contacts.size == 1 -> openContactChat(contacts.first().device)
            contacts.isNotEmpty() -> selectedTab = 3
            else -> showChatOverlay = true
        }
    }

    LaunchedEffect(requestedTab) {
        if (requestedTab != null) {
            selectedTab = requestedTab
            onConsumeRequestedTab()
        }
    }

    LaunchedEffect(openChatRequested) {
        if (openChatRequested) {
            activeCallState?.device?.let { chatViewModel.selectPeer(it) }
            showChatOverlay = true
            onConsumeOpenChat()
        }
    }

    LaunchedEffect(Unit) {
        viewModel.userMessage.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    val proUiHost = LocalProUiHost.current
    if (showProAccountOverlay && proUiHost.isProEdition) {
        proUiHost.AccountFlowOverlay(
            onCloseToOffline = { showProAccountOverlay = false },
            onOpenGlobalTrack = {
                showProAccountOverlay = false
                proHubInitialSection = 0
                showProHubOverlay = true
            }
        )
        return
    }

    if (showProHubOverlay && proUiHost.isProEdition) {
        proUiHost.ProHubOverlay(
            viewModel = viewModel,
            initialSection = proHubInitialSection,
            onClose = { showProHubOverlay = false }
        )
        return
    }

    if (showChatOverlay) {
        Box(modifier = modifier.fillMaxSize()) {
            ChatScreen(
                viewModel = chatViewModel,
                onBack = {
                    showChatOverlay = false
                    if (activeCallState != null) {
                        onReturnToActiveCall()
                    }
                },
                onShowMessage = { msg ->
                    coroutineScope.launch { snackbarHostState.showSnackbar(msg) }
                },
                modifier = Modifier.fillMaxSize()
            )
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
        return
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f))
                                    .border(
                                        1.dp,
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.3f),
                                        RoundedCornerShape(12.dp)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.ic_bluelink_logo),
                                    contentDescription = "BlueLink Logo",
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = proUiHost.displayName,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = proUiHost.subtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    },
                    actions = {
                        ConnectionStatusBadge(connectionState = connectionState)
                        if (proUiHost.isProEdition) {
                            Spacer(Modifier.width(4.dp))
                            proUiHost.AccountTopBarButton(
                                onOpenAccount = { showProAccountOverlay = true }
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        FilledTonalIconButton(
                            onClick = openPrimaryChatOrContacts,
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                            ),
                            modifier = Modifier.size(38.dp)
                        ) {
                            BadgedBox(
                                badge = {
                                    if (totalUnreadChat > 0) {
                                        Badge(containerColor = BlueLinkWhatsAppGreen, contentColor = Color.White) {
                                            Text(
                                                text = if (totalUnreadChat > 99) "99+" else "$totalUnreadChat",
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Chat,
                                    contentDescription = "Encrypted Chat & Media",
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                        Spacer(Modifier.width(4.dp))
                        FilledTonalIconButton(
                            onClick = { viewModel.refreshPairedDevices() },
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                            ),
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Refresh Devices",
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    )
                )
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                )
            }
        },
        bottomBar = {
            Column {
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                )
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface,
                    tonalElevation = 0.dp
                ) {
                    val navItemColors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.primary,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                        indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    NavigationBarItem(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        icon = { Icon(Icons.Default.Home, contentDescription = null) },
                        label = { Text("Home", maxLines = 1, softWrap = false, fontSize = 10.sp) },
                        colors = navItemColors
                    )
                    NavigationBarItem(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        icon = { Icon(Icons.Default.Explore, contentDescription = null) },
                        label = { Text("Find", maxLines = 1, softWrap = false, fontSize = 10.sp) },
                        colors = navItemColors
                    )
                    NavigationBarItem(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        icon = { Icon(Icons.Default.BluetoothSearching, contentDescription = null) },
                        label = { Text("Nearby", maxLines = 1, softWrap = false, fontSize = 10.sp) },
                        colors = navItemColors
                    )
                    NavigationBarItem(
                        selected = selectedTab == 3,
                        onClick = { selectedTab = 3 },
                        icon = {
                            BadgedBox(
                                badge = {
                                    if (totalUnreadChat > 0) {
                                        Badge(containerColor = BlueLinkWhatsAppGreen, contentColor = Color.White) {
                                            Text(
                                                text = if (totalUnreadChat > 99) "99+" else "$totalUnreadChat",
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            ) {
                                Icon(Icons.Default.Devices, contentDescription = null)
                            }
                        },
                        label = { Text("Paired", maxLines = 1, softWrap = false, fontSize = 10.sp) },
                        colors = navItemColors
                    )
                    NavigationBarItem(
                        selected = selectedTab == 4,
                        onClick = { selectedTab = 4 },
                        icon = {
                            BadgedBox(
                                badge = {
                                    if (securityDashboard.pendingVerificationCount > 0) {
                                        Badge(containerColor = BlueLinkAmber, contentColor = Color.Black) {
                                            Text(
                                                text = "${securityDashboard.pendingVerificationCount}",
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            ) {
                                Icon(Icons.Default.Shield, contentDescription = null)
                            }
                        },
                        label = { Text("Security", maxLines = 1, softWrap = false, fontSize = 10.sp) },
                        colors = navItemColors
                    )
                    NavigationBarItem(
                        selected = selectedTab == 5,
                        onClick = { selectedTab = 5 },
                        icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                        label = { Text("Settings", maxLines = 1, softWrap = false, fontSize = 10.sp) },
                        colors = navItemColors
                    )
                }
            }
        }
    ) { innerPadding ->
        Column(modifier = Modifier.padding(innerPadding).fillMaxSize()) {
            if (activeCallState != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.horizontalGradient(
                                listOf(Color(0xFF065F46), Color(0xFF047857))
                            )
                        )
                        .clickable { onReturnToActiveCall() }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.PhoneInTalk,
                            contentDescription = null,
                            tint = Color(0xFF6EE7B7),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Active Call: ${activeCallState.device.name}",
                            color = Color.White,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = "Return →",
                        color = Color(0xFFA7F3D0),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (selectedTab) {
                    0 -> HomeDashboard(
                        viewModel = viewModel,
                        activity = activity,
                        contacts = contacts,
                        unreadChatCount = totalUnreadChat,
                        onOpenChat = openPrimaryChatOrContacts,
                        onOpenFind = { selectedTab = 1 },
                        onOpenContactChat = openContactChat,
                        onViewAllPaired = { selectedTab = 3 },
                        onOpenProHub = { section ->
                            proHubInitialSection = section
                            showProHubOverlay = true
                        },
                        onRequestPermissions = onRequestPermissions
                    )
                    1 -> FindScreen(
                        onShowMessage = { msg ->
                            coroutineScope.launch { snackbarHostState.showSnackbar(msg) }
                        },
                        onReturnToActiveCall = onReturnToActiveCall
                    )
                    2 -> NearbyDevicesScreen(
                        viewModel = viewModel,
                        onRequestPermissions = onRequestPermissions,
                        onOpenContactChat = openContactChat
                    )
                    3 -> PairedDevicesScreen(
                        viewModel = viewModel,
                        contacts = contacts,
                        onOpenContactChat = openContactChat
                    )
                    4 -> PairingVerificationScreen(
                        viewModel = viewModel,
                        onOpenPairingFlow = {
                            selectedTab = if (contacts.isNotEmpty()) 3 else 2
                        }
                    )
                    5 -> SettingsScreen(viewModel = viewModel)
                }
            }
        }
    }
}

@Composable
fun HomeDashboard(
    viewModel: VoiceCallViewModel,
    activity: Activity?,
    contacts: List<ChatContactSummary> = emptyList(),
    unreadChatCount: Int = 0,
    onOpenChat: () -> Unit = {},
    onOpenFind: () -> Unit = {},
    onOpenContactChat: (BluetoothDeviceModel) -> Unit = {},
    onViewAllPaired: () -> Unit = {},
    onOpenProHub: (Int) -> Unit = {},
    onRequestPermissions: () -> Unit
) {
    val context = LocalContext.current
    val isBluetoothEnabled by viewModel.isBluetoothEnabled.collectAsStateWithLifecycle()
    val isDiscovering by viewModel.isDiscovering.collectAsStateWithLifecycle()
    val discoveredDevices by viewModel.discoveredDevices.collectAsStateWithLifecycle()
    val connectionState by viewModel.connectionState.collectAsStateWithLifecycle()
    val hasPermissions by viewModel.hasPermissions.collectAsStateWithLifecycle()
    val canUseFullScreenIntent by viewModel.canUseFullScreenIntent.collectAsStateWithLifecycle()

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.updatePermissionStatus(context)
    }

    val proUiHost = LocalProUiHost.current
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (proUiHost.isProEdition) {
            item(key = "pro_suite_entry") {
                proUiHost.DashboardEntryCard(onOpenProHub = onOpenProHub, modifier = Modifier)
            }
        }
        // Permission Alert Banner
        if (!hasPermissions) {
            item {
                ModernSurfaceCard(
                    containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.75f),
                    borderColor = MaterialTheme.colorScheme.error.copy(alpha = 0.4f)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ModernIconBadge(
                                icon = Icons.Default.Security,
                                tint = MaterialTheme.colorScheme.error,
                                size = 38.dp,
                                iconSize = 19.dp
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Permissions Required",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                Text(
                                    text = "Grant Bluetooth & Microphone access to connect and call nearby peers.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f)
                                )
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Button(
                            onClick = onRequestPermissions,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                        ) {
                            Text("Grant Permissions", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Full-Screen Call Alert Banner (Android 14+ USE_FULL_SCREEN_INTENT permission if revoked)
        if (!canUseFullScreenIntent) {
            item {
                ModernSurfaceCard(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                    borderColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ModernIconBadge(
                                icon = Icons.Default.Visibility,
                                tint = MaterialTheme.colorScheme.secondary,
                                size = 38.dp,
                                iconSize = 19.dp
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Enable Lock-Screen Call Alerts",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                                Text(
                                    text = "Allow full-screen notifications so incoming calls appear on the lock screen.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        FilledTonalButton(
                            onClick = {
                                try {
                                    context.startActivity(PermissionManager.createFullScreenIntentSettingsIntent(context))
                                } catch (_: Exception) {}
                            },
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Allow Full-Screen Calls")
                        }
                    }
                }
            }
        }

        // Bluetooth Disabled Banner
        if (!isBluetoothEnabled) {
            item {
                ModernSurfaceCard(
                    containerColor = BlueLinkAmber.copy(alpha = 0.14f),
                    borderColor = BlueLinkAmber.copy(alpha = 0.4f)
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ModernIconBadge(
                            icon = Icons.Default.BluetoothDisabled,
                            tint = BlueLinkAmber,
                            size = 42.dp,
                            iconSize = 21.dp
                        )
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Bluetooth is Turned Off",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Turn on Bluetooth in system settings to discover, chat, or call nearby peers.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // Modern Live Connection Hero Card
        item {
            HeroConnectionCard(
                connectionState = connectionState,
                isDiscovering = isDiscovering,
                contactsCount = contacts.size,
                onScanToggle = {
                    if (isDiscovering) viewModel.stopDiscovery() else viewModel.startDiscovery()
                },
                onMakeVisible = {
                    activity?.let { viewModel.requestDiscoverable(it) }
                },
                onOpenConnectedChat = { dev -> onOpenContactChat(dev) },
                onVoiceCall = { dev -> viewModel.startCall(dev) },
                onVideoCall = { dev -> viewModel.startVideoCall(dev) },
                onDisconnect = { viewModel.disconnectDevice() }
            )
        }

        // 2-Column Modern Quick Access Grid
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ModernQuickFeatureTile(
                    icon = Icons.AutoMirrored.Filled.Chat,
                    accent = BlueLinkWhatsAppGreen,
                    title = "Encrypted Chat",
                    subtitle = if (unreadChatCount > 0) "$unreadChatCount unread messages" else "Texts, photos & clips",
                    badgeText = if (unreadChatCount > 0) "$unreadChatCount" else null,
                    onClick = onOpenChat,
                    modifier = Modifier.weight(1f)
                )
                ModernQuickFeatureTile(
                    icon = Icons.Default.Explore,
                    accent = BlueLinkCyan,
                    title = "Find Friends",
                    subtitle = "Offline GPS & maps",
                    badgeText = null,
                    onClick = onOpenFind,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Paired Contacts Section
        item {
            ModernSectionHeader(
                title = "Paired Contacts",
                count = contacts.size,
                subtitle = "Tap any contact to open WhatsApp-style chat",
                trailing = if (contacts.size > 4) {
                    {
                        TextButton(onClick = onViewAllPaired) {
                            Text("See all", fontWeight = FontWeight.Bold)
                        }
                    }
                } else null
            )
        }

        if (contacts.isEmpty()) {
            item {
                ModernSurfaceCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        ModernIconBadge(
                            icon = Icons.Default.Devices,
                            tint = MaterialTheme.colorScheme.primary,
                            size = 46.dp,
                            iconSize = 22.dp
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "No Paired Contacts Yet",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Tap Scan Nearby or Make Visible to pair a phone, tablet, or Wear OS watch.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(contacts.take(4), key = { "paired_${it.device.address}" }) { contact ->
                ChatContactRow(
                    contact = contact,
                    onOpenChat = { onOpenContactChat(contact.device) },
                    onVoiceCallClick = { viewModel.startCall(contact.device) },
                    onVideoCallClick = { viewModel.startVideoCall(contact.device) },
                    onAutoConnectToggle = { enabled ->
                        viewModel.setDeviceAutoConnectEnabled(contact.device.address, enabled)
                    }
                )
            }
        }

        // Discovered Devices Section
        item {
            ModernSectionHeader(
                title = "Nearby Devices",
                count = discoveredDevices.size
            )
        }

        if (discoveredDevices.isEmpty()) {
            item {
                if (isDiscovering) {
                    ModernSurfaceCard {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = "Scanning for nearby BlueLink-capable devices...",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    EmptySectionText("No nearby devices found yet. Tap 'Scan Nearby' above to discover peers.")
                }
            }
        } else {
            items(discoveredDevices.take(4), key = { "discovered_${it.address}" }) { device ->
                DeviceItem(
                    device = device,
                    onCallClick = { viewModel.startCall(device) },
                    onVideoCallClick = { viewModel.startVideoCall(device) },
                    onConnectClick = { viewModel.connectDevice(device) },
                    onPairClick = { viewModel.pairDevice(device) },
                    onCardClick = if (device.isBonded) {
                        { onOpenContactChat(device) }
                    } else null
                )
            }
        }
    }
}

@Composable
private fun HeroConnectionCard(
    connectionState: BluetoothConnectionState,
    isDiscovering: Boolean,
    contactsCount: Int,
    onScanToggle: () -> Unit,
    onMakeVisible: () -> Unit,
    onOpenConnectedChat: (BluetoothDeviceModel) -> Unit,
    onVoiceCall: (BluetoothDeviceModel) -> Unit,
    onVideoCall: (BluetoothDeviceModel) -> Unit,
    onDisconnect: () -> Unit
) {
    val isConnected = connectionState is BluetoothConnectionState.Connected
    val accent = when (connectionState) {
        is BluetoothConnectionState.Connected -> BlueLinkEmerald
        is BluetoothConnectionState.Connecting -> BlueLinkAmber
        else -> MaterialTheme.colorScheme.primary
    }

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            accent.copy(alpha = 0.16f),
                            MaterialTheme.colorScheme.surfaceContainerLow
                        )
                    )
                )
                .padding(18.dp)
        ) {
            when (connectionState) {
                is BluetoothConnectionState.Connected -> {
                    val peer = connectionState.device
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ContactAvatar(
                                displayName = peer.name.ifBlank { peer.address },
                                address = peer.address,
                                isConnected = true,
                                size = 50.dp,
                                borderColor = MaterialTheme.colorScheme.surfaceContainerLow
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "CONNECTED PEER",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = BlueLinkEmerald,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.9.sp
                                )
                                Text(
                                    text = peer.name.ifBlank { peer.address },
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Direct RFCOMM • End-to-End Encrypted",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            FilledTonalIconButton(
                                onClick = onDisconnect,
                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                                    contentColor = MaterialTheme.colorScheme.error
                                ),
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.LinkOff,
                                    contentDescription = "Disconnect",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        Spacer(Modifier.height(14.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { onOpenConnectedChat(peer) },
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = BlueLinkWhatsAppGreen,
                                    contentColor = Color.White
                                ),
                                contentPadding = PaddingValues(vertical = 10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Chat", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                            FilledTonalButton(
                                onClick = { onVoiceCall(peer) },
                                shape = RoundedCornerShape(14.dp),
                                contentPadding = PaddingValues(vertical = 10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Call, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Call", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            }
                            FilledTonalButton(
                                onClick = { onVideoCall(peer) },
                                shape = RoundedCornerShape(14.dp),
                                contentPadding = PaddingValues(vertical = 10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Videocam, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Video", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            }
                        }
                    }
                }

                is BluetoothConnectionState.Connecting -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(
                            color = BlueLinkAmber,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(34.dp)
                        )
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text(
                                text = "CONNECTING...",
                                style = MaterialTheme.typography.labelSmall,
                                color = BlueLinkAmber,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp
                            )
                            Text(
                                text = connectionState.deviceName.ifBlank { connectionState.address },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Establishing encrypted Bluetooth RFCOMM link",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                else -> {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ModernIconBadge(
                                icon = Icons.Default.BluetoothConnected,
                                tint = MaterialTheme.colorScheme.primary,
                                size = 46.dp,
                                iconSize = 24.dp,
                                cornerRadius = 15.dp
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Ready for Offline Comms",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (contactsCount > 0) {
                                        "$contactsCount paired contacts ready • Zero data needed"
                                    } else {
                                        "Scan nearby to pair phones, tablets & watches"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Spacer(Modifier.height(14.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = onScanToggle,
                                shape = RoundedCornerShape(14.dp),
                                contentPadding = PaddingValues(vertical = 11.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                if (isDiscovering) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text("Scanning...", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                } else {
                                    Icon(Icons.Default.BluetoothSearching, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Scan Nearby", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                }
                            }

                            FilledTonalButton(
                                onClick = onMakeVisible,
                                shape = RoundedCornerShape(14.dp),
                                contentPadding = PaddingValues(vertical = 11.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Visibility, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Discoverable", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ModernQuickFeatureTile(
    icon: ImageVector,
    accent: Color,
    title: String,
    subtitle: String,
    badgeText: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    ModernSurfaceCard(
        onClick = onClick,
        borderColor = accent.copy(alpha = 0.28f),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                ModernIconBadge(
                    icon = icon,
                    tint = accent,
                    size = 40.dp,
                    iconSize = 20.dp,
                    cornerRadius = 13.dp
                )
                if (badgeText != null) {
                    Surface(
                        color = accent,
                        shape = CircleShape
                    ) {
                        Text(
                            text = badgeText,
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontSize = 11.sp
            )
        }
    }
}

@Composable
fun SectionHeader(title: String, count: Int) {
    ModernSectionHeader(title = title, count = count)
}

@Composable
fun EmptySectionText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 8.dp)
    )
}

@Composable
fun ConnectionStatusBadge(connectionState: BluetoothConnectionState) {
    val (color, text, shouldPulse) = when (connectionState) {
        is BluetoothConnectionState.Connected -> Triple(BlueLinkEmerald, "Online", true)
        is BluetoothConnectionState.Connecting -> Triple(BlueLinkAmber, "Linking", true)
        is BluetoothConnectionState.Listening -> Triple(BlueLinkCyan, "Ready", false)
        is BluetoothConnectionState.Disconnected -> Triple(Color(0xFF64748B), "Idle", false)
    }

    val pulseAlpha = if (shouldPulse) {
        val infiniteTransition = rememberInfiniteTransition(label = "statusPulse")
        infiniteTransition.animateFloat(
            initialValue = 0.45f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(900),
                repeatMode = RepeatMode.Reverse
            ),
            label = "dotAlpha"
        ).value
    } else {
        1f
    }

    Surface(
        shape = CircleShape,
        color = color.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .alpha(pulseAlpha)
                    .clip(CircleShape)
                    .background(color)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = color,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
