package com.bluelink.voice.ui.screens

import android.app.Activity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothDisabled
import androidx.compose.material.icons.filled.BluetoothSearching
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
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
import com.bluelink.voice.ui.components.DeviceItem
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
    val contacts by chatViewModel.contacts.collectAsStateWithLifecycle()
    val totalUnreadChat by chatViewModel.totalUnreadCount.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var selectedTab by remember { mutableIntStateOf(0) }
    var showChatOverlay by remember { mutableStateOf(false) }

    val openContactChat: (BluetoothDeviceModel) -> Unit = { device ->
        chatViewModel.selectPeer(device)
        showChatOverlay = true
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
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            painter = painterResource(id = com.bluelink.voice.R.drawable.ic_bluelink_logo),
                            contentDescription = "BlueLink Logo",
                            modifier = Modifier.size(32.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "BlueLink",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Direct Bluetooth Voice Calling",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 11.sp
                            )
                        }
                    }
                },
                actions = {
                    ConnectionStatusBadge(connectionState = connectionState)
                    Spacer(Modifier.width(4.dp))
                    IconButton(
                        onClick = {
                            val connected = (connectionState as? BluetoothConnectionState.Connected)?.device
                            when {
                                connected != null -> openContactChat(connected)
                                contacts.size == 1 -> openContactChat(contacts.first().device)
                                contacts.isNotEmpty() -> selectedTab = 3
                                else -> showChatOverlay = true
                            }
                        }
                    ) {
                        BadgedBox(
                            badge = {
                                if (totalUnreadChat > 0) {
                                    Badge {
                                        Text(
                                            text = if (totalUnreadChat > 99) "99+" else "$totalUnreadChat",
                                            fontSize = 10.sp
                                        )
                                    }
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Chat,
                                contentDescription = "Encrypted Chat & Media"
                            )
                        }
                    }
                    IconButton(onClick = { viewModel.refreshPairedDevices() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh Devices")
                    }
                    IconButton(onClick = { selectedTab = 5 }) {
                        Icon(Icons.Default.Info, contentDescription = "About & Settings")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Default.Home, contentDescription = null) },
                    label = { Text("Home", maxLines = 1, softWrap = false, fontSize = 10.sp) }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.Explore, contentDescription = null) },
                    label = { Text("Find", maxLines = 1, softWrap = false, fontSize = 10.sp) }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Default.BluetoothSearching, contentDescription = null) },
                    label = { Text("Nearby", maxLines = 1, softWrap = false, fontSize = 10.sp) }
                )
                NavigationBarItem(
                    selected = selectedTab == 3,
                    onClick = { selectedTab = 3 },
                    icon = {
                        BadgedBox(
                            badge = {
                                if (totalUnreadChat > 0) {
                                    Badge {
                                        Text(
                                            text = if (totalUnreadChat > 99) "99+" else "$totalUnreadChat",
                                            fontSize = 9.sp
                                        )
                                    }
                                }
                            }
                        ) {
                            Icon(Icons.Default.Devices, contentDescription = null)
                        }
                    },
                    label = { Text("Paired", maxLines = 1, softWrap = false, fontSize = 10.sp) }
                )
                NavigationBarItem(
                    selected = selectedTab == 4,
                    onClick = { selectedTab = 4 },
                    icon = { Icon(Icons.Default.Shield, contentDescription = null) },
                    label = { Text("Security", maxLines = 1, softWrap = false, fontSize = 10.sp) }
                )
                NavigationBarItem(
                    selected = selectedTab == 5,
                    onClick = { selectedTab = 5 },
                    icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                    label = { Text("Settings", maxLines = 1, softWrap = false, fontSize = 10.sp) }
                )
            }
        }
    ) { innerPadding ->
        Column(modifier = Modifier.padding(innerPadding).fillMaxSize()) {
            if (activeCallState != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF065F46))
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
                        text = "Return to Call →",
                        color = Color(0xFF6EE7B7),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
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
                        onOpenChat = {
                            val connected = (connectionState as? BluetoothConnectionState.Connected)?.device
                            when {
                                connected != null -> openContactChat(connected)
                                contacts.size == 1 -> openContactChat(contacts.first().device)
                                contacts.isNotEmpty() -> selectedTab = 3
                                else -> showChatOverlay = true
                            }
                        },
                        onOpenContactChat = openContactChat,
                        onViewAllPaired = { selectedTab = 3 },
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
                    4 -> PairingVerificationScreen(viewModel = viewModel)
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
    onOpenContactChat: (BluetoothDeviceModel) -> Unit = {},
    onViewAllPaired: () -> Unit = {},
    onRequestPermissions: () -> Unit
) {
    val context = LocalContext.current
    val isBluetoothEnabled by viewModel.isBluetoothEnabled.collectAsStateWithLifecycle()
    val isDiscovering by viewModel.isDiscovering.collectAsStateWithLifecycle()
    val discoveredDevices by viewModel.discoveredDevices.collectAsStateWithLifecycle()
    val hasPermissions by viewModel.hasPermissions.collectAsStateWithLifecycle()
    val canUseFullScreenIntent by viewModel.canUseFullScreenIntent.collectAsStateWithLifecycle()

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.updatePermissionStatus(context)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Permission Alert Banner
        if (!hasPermissions) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.Security,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Permissions Required",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Bluetooth and Microphone access are needed to discover nearby devices and transmit live two-way voice audio.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Spacer(Modifier.height(12.dp))
                        Button(
                            onClick = onRequestPermissions,
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                        ) {
                            Text("Grant Permissions")
                        }
                    }
                }
            }
        }

        // Full-Screen Call Alert Banner (Android 14+ USE_FULL_SCREEN_INTENT permission if revoked)
        if (!canUseFullScreenIntent) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.Visibility,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Enable Full-Screen Call Alerts",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Allow full-screen call notifications so incoming calls can appear on the lock screen.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = {
                                try {
                                    context.startActivity(PermissionManager.createFullScreenIntentSettingsIntent(context))
                                } catch (_: Exception) {}
                            }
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
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.BluetoothDisabled,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary
                        )
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Bluetooth is Disabled",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                            Text(
                                text = "Please turn on Bluetooth in your device settings to make or receive calls.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                    }
                }
            }
        }

        // Quick Actions: Scan Devices & Make Discoverable
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        if (activity != null) {
                            viewModel.requestDiscoverable(activity)
                        }
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.Visibility, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Discoverable", fontSize = 13.sp)
                }

                ElevatedButton(
                    onClick = {
                        if (isDiscovering) {
                            viewModel.stopDiscovery()
                        } else {
                            viewModel.startDiscovery()
                        }
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.elevatedButtonColors(
                        containerColor = if (isDiscovering) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.primary,
                        contentColor = if (isDiscovering) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    if (isDiscovering) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Scanning...", fontSize = 13.sp)
                    } else {
                        Icon(Icons.Default.BluetoothSearching, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Scan Nearby", fontSize = 13.sp)
                    }
                }
            }
        }

        // Encrypted Chat & Camera Media Sharing Quick Card
        item {
            Card(
                onClick = onOpenChat,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)),
                shape = RoundedCornerShape(16.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.PhotoCamera,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "Encrypted Chat & Camera",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                if (unreadChatCount > 0) {
                                    Spacer(Modifier.width(8.dp))
                                    Badge {
                                        Text("$unreadChatCount new", fontSize = 10.sp)
                                    }
                                }
                            }
                            Text(
                                text = "Send E2EE texts, WebP photos & compressed video clips offline",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 11.sp
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Chat,
                        contentDescription = "Open Chat",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        // Paired Contacts Section
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Paired Contacts",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer)
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "${contacts.size}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                if (contacts.size > 4) {
                    TextButton(onClick = onViewAllPaired) {
                        Text("See all (${contacts.size})")
                    }
                }
            }
        }

        if (contacts.isEmpty()) {
            item {
                EmptySectionText("No paired contacts found. Tap 'Scan Nearby' or make your phone discoverable to pair with a peer.")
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
            SectionHeader(title = "Discovered Devices", count = discoveredDevices.size)
        }

        if (discoveredDevices.isEmpty()) {
            item {
                if (isDiscovering) {
                    Row(
                        modifier = Modifier.padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("Searching for nearby Bluetooth devices...", style = MaterialTheme.typography.bodySmall)
                    }
                } else {
                    EmptySectionText("No nearby devices found yet. Tap 'Scan Nearby' to search.")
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
fun SectionHeader(title: String, count: Int) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer)
                .padding(horizontal = 8.dp, vertical = 2.dp)
        ) {
            Text(
                text = "$count",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                fontWeight = FontWeight.Bold
            )
        }
    }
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
    val (color, text) = when (connectionState) {
        is BluetoothConnectionState.Connected -> Pair(Color(0xFF16A34A), "Connected")
        is BluetoothConnectionState.Connecting -> Pair(Color(0xFFEAB308), "Connecting")
        is BluetoothConnectionState.Listening -> Pair(Color(0xFF0284C7), "Listening")
        is BluetoothConnectionState.Disconnected -> Pair(Color(0xFF64748B), "Ready")
    }

    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(color.copy(alpha = 0.15f))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(6.dp)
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
