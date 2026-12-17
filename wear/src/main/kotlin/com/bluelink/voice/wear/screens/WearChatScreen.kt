package com.bluelink.voice.wear.screens

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberOverscrollEffect
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalScrollCaptureInProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ListHeaderDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.ScrollIndicator
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.SwitchButton
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TitleCard
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import androidx.wear.compose.ui.tooling.preview.WearPreviewDevices
import com.bluelink.voice.chat.ChatMediaType
import com.bluelink.voice.chat.ChatMessage
import com.bluelink.voice.chat.ChatTransferState
import com.bluelink.voice.common.BluetoothConnectionState
import com.bluelink.voice.common.BluetoothDeviceModel
import com.bluelink.voice.wear.theme.BlueLinkWearTheme
import com.bluelink.voice.wear.viewmodel.WearChatViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val WATCH_QUICK_REPLIES = listOf(
    "On my way",
    "Where are you?",
    "I'm safe here",
    "Check Find",
    "Call me",
    "OK"
)

@Composable
fun WearChatScreen(
    viewModel: WearChatViewModel
) {
    val connectionState by viewModel.connectionState.collectAsStateWithLifecycle()
    val isEncrypted by viewModel.isEncryptedSessionReady.collectAsStateWithLifecycle()
    val isAuthorized by viewModel.isPeerAuthorized.collectAsStateWithLifecycle()
    val pairedDevices by viewModel.pairedDevices.collectAsStateWithLifecycle()
    val autoConnectSettings by viewModel.autoConnectSettings.collectAsStateWithLifecycle()
    val selectedPeer by viewModel.selectedPeer.collectAsStateWithLifecycle()
    val unreadCounts by viewModel.unreadCounts.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()

    DisposableEffect(viewModel) {
        viewModel.setChatVisible(true)
        onDispose {
            viewModel.setChatVisible(false)
        }
    }

    WearChatContent(
        connectionState = connectionState,
        isEncryptedSessionReady = isEncrypted,
        isPeerAuthorized = isAuthorized,
        pairedDevices = pairedDevices,
        selectedPeer = selectedPeer,
        isSelectedAutoConnectEnabled = selectedPeer?.let { autoConnectSettings.isDeviceEnabled(it.address) } == true,
        unreadCounts = unreadCounts,
        messages = messages,
        onSelectPeer = { viewModel.selectPeer(it) },
        onConnect = { viewModel.connectToSelectedPeer() },
        onDisconnect = { viewModel.disconnectPeer() },
        onVoiceCall = { viewModel.startVoiceCallWithSelected() },
        onVideoCall = { viewModel.startVideoCallWithSelected() },
        onToggleAutoConnect = { enabled ->
            selectedPeer?.let { viewModel.setDeviceAutoConnectEnabled(it.address, enabled) }
        },
        onVerifyPeer = { viewModel.verifyCurrentPeer() },
        onSendText = { viewModel.sendText(it) },
        onClearChat = { viewModel.clearCurrentChat() }
    )
}

@Composable
fun WearChatContent(
    connectionState: BluetoothConnectionState,
    isEncryptedSessionReady: Boolean,
    isPeerAuthorized: Boolean,
    pairedDevices: List<BluetoothDeviceModel>,
    selectedPeer: BluetoothDeviceModel?,
    unreadCounts: Map<String, Int>,
    messages: List<ChatMessage>,
    onSelectPeer: (BluetoothDeviceModel) -> Unit,
    onConnect: () -> Unit,
    onVerifyPeer: () -> Unit,
    onSendText: (String) -> Boolean,
    onClearChat: () -> Unit,
    isSelectedAutoConnectEnabled: Boolean = false,
    onDisconnect: () -> Unit = {},
    onVoiceCall: () -> Unit = {},
    onVideoCall: () -> Unit = {},
    onToggleAutoConnect: (Boolean) -> Unit = {}
) {
    val listState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()

    var showReplyDialog by remember { mutableStateOf(false) }
    var showPeerPicker by remember { mutableStateOf(false) }
    var showContactInfo by remember { mutableStateOf(false) }
    var previewImagePath by remember { mutableStateOf<String?>(null) }
    var customReplyText by remember { mutableStateOf("") }

    val isConnectedToSelected = (connectionState as? BluetoothConnectionState.Connected)
        ?.device?.address == selectedPeer?.address && selectedPeer != null

    val edgeLabel = when {
        selectedPeer == null -> "Select Peer"
        !isConnectedToSelected -> "Connect"
        else -> "Reply"
    }
    val onEdgeClick: () -> Unit = when {
        selectedPeer == null -> { { showPeerPicker = true } }
        !isConnectedToSelected -> onConnect
        else -> { { showReplyDialog = true } }
    }

    ScreenScaffold(
        scrollState = listState,
        scrollIndicator = {
            if (!LocalScrollCaptureInProgress.current) {
                ScrollIndicator(state = listState)
            }
        },
        edgeButton = {
            EdgeButton(
                onClick = onEdgeClick,
                modifier = Modifier.scrollable(
                    listState,
                    orientation = Orientation.Vertical,
                    reverseDirection = true,
                    overscrollEffect = rememberOverscrollEffect()
                )
            ) {
                Text(
                    text = edgeLabel,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    ) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = contentPadding,
            modifier = Modifier.fillMaxSize()
        ) {
            item {
                ListHeader(
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                        .minimumVerticalContentPadding(ListHeaderDefaults.minimumTopListContentPadding),
                    transformation = SurfaceTransformation(transformationSpec)
                ) {
                    Text(
                        text = selectedPeer?.name?.ifBlank { "Chat" } ?: "Chat",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            item {
                FilledTonalButton(
                    onClick = {
                        if (selectedPeer != null) showContactInfo = true else showPeerPicker = true
                    },
                    icon = {
                        Icon(
                            imageVector = Icons.Default.People,
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize)
                        )
                    },
                    label = {
                        Text(
                            text = selectedPeer?.name?.ifBlank { selectedPeer.address } ?: "Choose Contact",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    secondaryLabel = {
                        val status = when {
                            isConnectedToSelected && isEncryptedSessionReady -> "Online • E2EE • Info"
                            isConnectedToSelected -> "Connected • Contact info"
                            selectedPeer != null -> "Offline • Tap for info"
                            else -> "No paired contacts"
                        }
                        Text(status, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                        .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                    transformation = SurfaceTransformation(transformationSpec)
                )
            }

            if (isConnectedToSelected && !isPeerAuthorized) {
                item {
                    Button(
                        onClick = onVerifyPeer,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.tertiary,
                            contentColor = MaterialTheme.colorScheme.onTertiary
                        ),
                        icon = {
                            Icon(
                                imageVector = Icons.Default.Shield,
                                contentDescription = null,
                                modifier = Modifier.size(ButtonDefaults.IconSize)
                            )
                        },
                        label = { Text("Authorize Chat", maxLines = 1) },
                        secondaryLabel = { Text("Trust connected peer", maxLines = 1) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec)
                            .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                        transformation = SurfaceTransformation(transformationSpec)
                    )
                }
            }

            if (isConnectedToSelected) {
                item {
                    Button(
                        onClick = { showReplyDialog = true },
                        icon = {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Send,
                                contentDescription = null,
                                modifier = Modifier.size(ButtonDefaults.IconSize)
                            )
                        },
                        label = { Text("Quick Reply", maxLines = 1) },
                        secondaryLabel = { Text("Send preset or custom text", maxLines = 1) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec)
                            .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                        transformation = SurfaceTransformation(transformationSpec)
                    )
                }
            }

            if (messages.isEmpty()) {
                item {
                    TitleCard(
                        title = { Text("No messages", maxLines = 1) },
                        subtitle = {
                            Text(
                                text = "Encrypted offline Bluetooth messages appear here",
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        time = {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Chat,
                                contentDescription = null,
                                modifier = Modifier.size(ButtonDefaults.IconSize),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec)
                            .minimumVerticalContentPadding(CardDefaults.minimumVerticalListContentPadding),
                        transformation = SurfaceTransformation(transformationSpec)
                    )
                }
            } else {
                // Show newest messages first so incoming updates are immediately visible on watch.
                items(messages.asReversed(), key = { it.id }) { msg ->
                    val timeStr = remember(msg.timestampMs) {
                        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(msg.timestampMs))
                    }
                    val statusTag = when (msg.transferState) {
                        ChatTransferState.SENDING -> "Sending"
                        ChatTransferState.RECEIVING -> "Receiving"
                        ChatTransferState.DELIVERED -> "Delivered"
                        ChatTransferState.FAILED -> "Failed"
                        else -> if (msg.isOutgoing) "Sent" else "E2EE"
                    }
                    TitleCard(
                        title = {
                            Text(
                                text = if (msg.isOutgoing) "You" else msg.peerName.ifBlank { "Peer" },
                                color = if (msg.isOutgoing) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.tertiary
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        time = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Lock,
                                    contentDescription = null,
                                    modifier = Modifier.size(10.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = " $timeStr",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        },
                        subtitle = {
                            Text(
                                text = statusTag,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (msg.transferState == ChatTransferState.FAILED) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        },
                        colors = CardDefaults.cardColors(
                            containerColor = if (msg.isOutgoing) {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec)
                            .minimumVerticalContentPadding(CardDefaults.minimumVerticalListContentPadding),
                        transformation = SurfaceTransformation(transformationSpec)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            val attachment = msg.media
                            if (attachment?.mediaType == ChatMediaType.IMAGE && !attachment.localFilePath.isNullOrBlank()) {
                                WearChatImageThumbnail(
                                    filePath = attachment.localFilePath!!,
                                    onClick = { previewImagePath = attachment.localFilePath }
                                )
                            } else if (attachment?.mediaType == ChatMediaType.VIDEO) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Videocam,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "Video clip (${(attachment.durationMs / 1000L).coerceAtLeast(1L)}s)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            if (msg.text.isNotBlank()) {
                                Text(
                                    text = msg.text,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                    }
                }

                item {
                    FilledTonalButton(
                        onClick = onClearChat,
                        icon = {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(ButtonDefaults.IconSize)
                            )
                        },
                        label = { Text("Clear Chat", maxLines = 1) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec)
                            .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                        transformation = SurfaceTransformation(transformationSpec)
                    )
                }
            }
        }
    }

    // Quick Reply & Custom Text Dialog
    AlertDialog(
        visible = showReplyDialog,
        onDismissRequest = { showReplyDialog = false },
        title = { Text("Send Message", maxLines = 1) },
        edgeButton = {
            AlertDialogDefaults.EdgeButton(onClick = { showReplyDialog = false }) {
                Text("Close")
            }
        }
    ) {
        item {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    if (customReplyText.isEmpty()) {
                        Text(
                            text = "Type or dictate...",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    BasicTextField(
                        value = customReplyText,
                        onValueChange = { customReplyText = it },
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (customReplyText.isNotBlank()) {
                    Button(
                        onClick = {
                            if (onSendText(customReplyText.trim())) {
                                customReplyText = ""
                                showReplyDialog = false
                            }
                        },
                        icon = {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Send,
                                contentDescription = null,
                                modifier = Modifier.size(ButtonDefaults.IconSize)
                            )
                        },
                        label = { Text("Send Text", maxLines = 1) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        items(WATCH_QUICK_REPLIES) { preset ->
            FilledTonalButton(
                onClick = {
                    if (onSendText(preset)) {
                        showReplyDialog = false
                    }
                },
                label = {
                    Text(
                        text = preset,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    // WhatsApp-style Contact Info & Actions Dialog
    AlertDialog(
        visible = showContactInfo && selectedPeer != null,
        onDismissRequest = { showContactInfo = false },
        title = {
            Text(
                text = selectedPeer?.name?.ifBlank { selectedPeer.address }.orEmpty(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Text(
                text = selectedPeer?.address.orEmpty(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        edgeButton = {
            AlertDialogDefaults.EdgeButton(onClick = { showContactInfo = false }) {
                Text("Close")
            }
        }
    ) {
        if (selectedPeer != null) {
            item {
                Button(
                    onClick = {
                        showContactInfo = false
                        onVoiceCall()
                    },
                    icon = {
                        Icon(
                            imageVector = Icons.Default.Call,
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize)
                        )
                    },
                    label = { Text("Voice Call") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            item {
                FilledTonalButton(
                    onClick = {
                        showContactInfo = false
                        onVideoCall()
                    },
                    icon = {
                        Icon(
                            imageVector = Icons.Default.Videocam,
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize)
                        )
                    },
                    label = { Text("Video Call") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            item {
                FilledTonalButton(
                    onClick = {
                        showContactInfo = false
                        if (isConnectedToSelected) onDisconnect() else onConnect()
                    },
                    icon = {
                        Icon(
                            imageVector = Icons.Default.Link,
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize)
                        )
                    },
                    label = { Text(if (isConnectedToSelected) "Disconnect" else "Connect") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            item {
                SwitchButton(
                    checked = isSelectedAutoConnectEnabled,
                    onCheckedChange = onToggleAutoConnect,
                    label = { Text("Auto-Connect") },
                    secondaryLabel = {
                        Text(if (isSelectedAutoConnectEnabled) "Enabled" else "Disabled")
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (pairedDevices.size > 1) {
                item {
                    FilledTonalButton(
                        onClick = {
                            showContactInfo = false
                            showPeerPicker = true
                        },
                        icon = {
                            Icon(
                                imageVector = Icons.Default.People,
                                contentDescription = null,
                                modifier = Modifier.size(ButtonDefaults.IconSize)
                            )
                        },
                        label = { Text("Switch Contact") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }

    // Peer Picker Dialog
    AlertDialog(
        visible = showPeerPicker,
        onDismissRequest = { showPeerPicker = false },
        title = { Text("Contacts", maxLines = 1) },
        edgeButton = {
            AlertDialogDefaults.EdgeButton(onClick = { showPeerPicker = false }) {
                Text("Close")
            }
        }
    ) {
        if (pairedDevices.isEmpty()) {
            item {
                Text(
                    text = "Pair a BlueLink device first",
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            items(pairedDevices, key = { it.address }) { dev ->
                val unread = unreadCounts[dev.address] ?: 0
                Button(
                    onClick = {
                        onSelectPeer(dev)
                        showPeerPicker = false
                    },
                    label = {
                        Text(
                            text = dev.name.ifBlank { dev.address },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    secondaryLabel = {
                        val note = when {
                            unread > 0 -> "$unread unread"
                            dev.isConnected -> "Connected"
                            else -> dev.address
                        }
                        Text(note, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

    // Full-screen Received Image Preview Dialog
    val activeImage = previewImagePath
    AlertDialog(
        visible = activeImage != null,
        onDismissRequest = { previewImagePath = null },
        title = { Text("Photo", maxLines = 1) },
        edgeButton = {
            AlertDialogDefaults.EdgeButton(onClick = { previewImagePath = null }) {
                Text("Close")
            }
        }
    ) {
        if (activeImage != null) {
            item {
                WearChatImageThumbnail(
                    filePath = activeImage,
                    onClick = { previewImagePath = null },
                    heightDp = 148
                )
            }
        }
    }
}

@Composable
private fun WearChatImageThumbnail(
    filePath: String,
    onClick: () -> Unit,
    heightDp: Int = 96
) {
    val imageBitmap by produceState<ImageBitmap?>(initialValue = null, key1 = filePath) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val file = File(filePath)
                if (!file.exists()) return@runCatching null
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, bounds)
                val maxDim = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
                val sampleSize = (maxDim / 480).coerceAtLeast(1)
                val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                BitmapFactory.decodeFile(file.absolutePath, opts)?.asImageBitmap()
            }.getOrNull()
        }
    }

    val loaded = imageBitmap
    if (loaded != null) {
        Image(
            bitmap = loaded,
            contentDescription = "Received photo",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .height(heightDp.dp)
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onClick)
        )
    } else {
        Text(
            text = "Loading photo...",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Medium
        )
    }
}

@WearPreviewDevices
@Composable
private fun WearChatPreview() {
    BlueLinkWearTheme {
        AppScaffold {
            WearChatContent(
                connectionState = BluetoothConnectionState.Connected(
                    BluetoothDeviceModel("Pixel 9 Pro", "AA:BB:CC:DD:EE:FF", isBonded = true)
                ),
                isEncryptedSessionReady = true,
                isPeerAuthorized = true,
                pairedDevices = listOf(
                    BluetoothDeviceModel("Pixel 9 Pro", "AA:BB:CC:DD:EE:FF", isBonded = true, isConnected = true)
                ),
                selectedPeer = BluetoothDeviceModel("Pixel 9 Pro", "AA:BB:CC:DD:EE:FF", isBonded = true, isConnected = true),
                unreadCounts = emptyMap(),
                messages = listOf(
                    ChatMessage(
                        id = "1",
                        peerAddress = "AA:BB:CC:DD:EE:FF",
                        peerName = "Pixel 9 Pro",
                        isOutgoing = false,
                        timestampMs = System.currentTimeMillis() - 30_000L,
                        text = "Meet at the north trailhead!"
                    ),
                    ChatMessage(
                        id = "2",
                        peerAddress = "AA:BB:CC:DD:EE:FF",
                        peerName = "Pixel 9 Pro",
                        isOutgoing = true,
                        timestampMs = System.currentTimeMillis(),
                        text = "On my way",
                        transferState = ChatTransferState.DELIVERED
                    )
                ),
                onSelectPeer = {},
                onConnect = {},
                onVerifyPeer = {},
                onSendText = { true },
                onClearChat = {}
            )
        }
    }
}
