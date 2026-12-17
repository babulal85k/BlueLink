package com.bluelink.voice.chat

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.widget.MediaController
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.BluetoothDisabled
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bluelink.voice.common.BluetoothConnectionState
import com.bluelink.voice.ui.components.ContactAvatar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.max

private val ChatBgTop = Color(0xFF0B141A)
private val ChatBgBottom = Color(0xFF080F14)
private val ChatHeaderBg = Color(0xFF1F2C34)
private val ChatCardBg = Color(0xFF111B21)
private val ChatInputBg = Color(0xFF202C33)
private val ChatBubbleIncoming = Color(0xFF202C33)
private val ChatBubbleOutgoing = Color(0xFF005C4B)
private val ChatAccentGreen = Color(0xFF00A884)
private val ChatCyan = Color(0xFF53BDEB)
private val ChatEmerald = Color(0xFF25D366)
private val ChatAmber = Color(0xFFF59E0B)
private val ChatRed = Color(0xFFEF4444)

@Composable
fun ChatScreen(
    viewModel: ChatViewModel,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val selectedPeer by viewModel.selectedPeer.collectAsStateWithLifecycle()
    val selectedContact by viewModel.selectedContact.collectAsStateWithLifecycle()
    val contacts by viewModel.contacts.collectAsStateWithLifecycle()
    val pairedDevices by viewModel.pairedDevices.collectAsStateWithLifecycle()
    val connectionState by viewModel.connectionState.collectAsStateWithLifecycle()
    val isEncryptedSessionReady by viewModel.isEncryptedSessionReady.collectAsStateWithLifecycle()
    val isPeerAuthorized by viewModel.isPeerAuthorized.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val unreadCounts by viewModel.unreadCounts.collectAsStateWithLifecycle()

    var draftText by remember { mutableStateOf("") }
    var showCameraCapture by remember { mutableStateOf(false) }
    var showPeerPicker by remember { mutableStateOf(false) }
    var showContactInfo by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showClearDialog by remember { mutableStateOf(false) }
    var activeMediaPreview by remember { mutableStateOf<ChatMediaAttachment?>(null) }

    // Gallery photo picker + live optimization preview
    var pickedPhotoUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var pickedPreset by remember { mutableStateOf(OptimizationPreset.BALANCED) }
    var pickedOptimized by remember { mutableStateOf<OptimizedMediaResult?>(null) }
    var isOptimizingPick by remember { mutableStateOf(false) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            pickedPhotoUri = uri
            pickedPreset = OptimizationPreset.BALANCED
        }
    }

    LaunchedEffect(pickedPhotoUri, pickedPreset) {
        val uri = pickedPhotoUri ?: return@LaunchedEffect
        isOptimizingPick = true
        try {
            val prevFile = pickedOptimized?.file
            val optimized = MediaOptimizer.optimizePhotoFromUri(context, uri, pickedPreset)
            if (prevFile != null && prevFile.absolutePath != optimized.file.absolutePath) {
                runCatching { prevFile.delete() }
            }
            pickedOptimized = optimized
        } catch (e: Exception) {
            onShowMessage(e.message ?: "Failed to optimize selected image")
            pickedPhotoUri = null
        } finally {
            isOptimizingPick = false
        }
    }

    DisposableEffect(Unit) {
        viewModel.setChatVisible(true)
        onDispose {
            viewModel.setChatVisible(false)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { msg ->
            onShowMessage(msg)
        }
    }

    val listState = rememberLazyListState()
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    BackHandler {
        when {
            showCameraCapture -> showCameraCapture = false
            pickedOptimized != null -> {
                pickedOptimized?.file?.let { runCatching { it.delete() } }
                pickedOptimized = null
                pickedPhotoUri = null
            }
            activeMediaPreview != null -> activeMediaPreview = null
            showContactInfo -> showContactInfo = false
            else -> onBack()
        }
    }

    if (showCameraCapture) {
        CameraCaptureScreen(
            peerName = selectedPeer?.name ?: "Contact",
            onClose = { showCameraCapture = false },
            onSendOptimizedMedia = { media, caption ->
                val started = viewModel.sendOptimizedMedia(media, caption)
                showCameraCapture = false
                if (!started) {
                    runCatching { media.file.delete() }
                }
            },
            modifier = modifier
        )
        return
    }

    val pendingPick = pickedOptimized
    if (pendingPick != null) {
        OptimizedMediaPreviewSheet(
            media = pendingPick,
            peerName = selectedPeer?.name ?: "Contact",
            selectedPreset = pickedPreset,
            isProcessing = isOptimizingPick,
            onPresetSelected = { pickedPreset = it },
            onRetake = {
                runCatching { pendingPick.file.delete() }
                pickedOptimized = null
                pickedPhotoUri = null
            },
            onSend = { caption ->
                val started = viewModel.sendOptimizedMedia(pendingPick, caption)
                if (!started) {
                    runCatching { pendingPick.file.delete() }
                }
                pickedOptimized = null
                pickedPhotoUri = null
            },
            modifier = modifier
        )
        return
    }

    val peer = selectedPeer
    val isConnectedToPeer = peer != null &&
        (connectionState as? BluetoothConnectionState.Connected)?.device?.address == peer.address
    val isConnectingToPeer = peer != null &&
        (connectionState as? BluetoothConnectionState.Connecting)?.address == peer.address
    val canTransmit = isConnectedToPeer && isEncryptedSessionReady

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(ChatBgTop, ChatBgBottom)))
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        // WhatsApp-style Contact Header Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(ChatHeaderBg)
                .padding(horizontal = 4.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = Color.White
                )
            }

            if (peer != null) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { showContactInfo = true }
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ContactAvatar(
                        displayName = peer.name.ifBlank { peer.address },
                        address = peer.address,
                        isConnected = isConnectedToPeer,
                        isConnecting = isConnectingToPeer,
                        size = 40.dp,
                        borderColor = ChatHeaderBg
                    )

                    Spacer(Modifier.width(10.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = peer.name.ifBlank { peer.address },
                                color = Color.White,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (selectedContact?.isVerified == true || (isConnectedToPeer && isPeerAuthorized)) {
                                Spacer(Modifier.width(4.dp))
                                Icon(
                                    imageVector = Icons.Default.VerifiedUser,
                                    contentDescription = "Verified contact",
                                    tint = ChatEmerald,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                        Text(
                            text = when {
                                canTransmit -> "online • E2EE"
                                isConnectedToPeer -> "securing E2EE..."
                                isConnectingToPeer -> "connecting..."
                                else -> "tap here for contact info"
                            },
                            color = when {
                                canTransmit -> ChatEmerald
                                isConnectedToPeer || isConnectingToPeer -> ChatAmber
                                else -> Color(0xFF94A3B8)
                            },
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            } else {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "No Paired Contacts",
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Pair a device to start chatting",
                        color = Color(0xFF94A3B8),
                        fontSize = 12.sp
                    )
                }
            }

            if (peer != null) {
                IconButton(onClick = { viewModel.startVideoCallWithSelected() }) {
                    Icon(
                        imageVector = Icons.Default.Videocam,
                        contentDescription = "Video Call",
                        tint = Color.White
                    )
                }
                IconButton(onClick = { viewModel.startVoiceCallWithSelected() }) {
                    Icon(
                        imageVector = Icons.Default.Call,
                        contentDescription = "Voice Call",
                        tint = Color.White
                    )
                }
                Box {
                    IconButton(onClick = { showOverflowMenu = true }) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "More options",
                            tint = Color.White
                        )
                    }
                    DropdownMenu(
                        expanded = showOverflowMenu,
                        onDismissRequest = { showOverflowMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Contact info") },
                            onClick = {
                                showOverflowMenu = false
                                showContactInfo = true
                            }
                        )
                        if (isConnectedToPeer) {
                            DropdownMenuItem(
                                text = { Text("Disconnect Bluetooth") },
                                onClick = {
                                    showOverflowMenu = false
                                    viewModel.disconnectPeer()
                                }
                            )
                            if (!isPeerAuthorized) {
                                DropdownMenuItem(
                                    text = { Text("Verify & Trust contact") },
                                    onClick = {
                                        showOverflowMenu = false
                                        viewModel.verifyCurrentPeer()
                                        onShowMessage("Contact verified and trusted")
                                    }
                                )
                            }
                        } else {
                            DropdownMenuItem(
                                text = { Text("Connect Bluetooth") },
                                onClick = {
                                    showOverflowMenu = false
                                    viewModel.connectToSelectedPeer()
                                }
                            )
                        }
                        if (pairedDevices.size > 1) {
                            DropdownMenuItem(
                                text = { Text("Switch contact") },
                                onClick = {
                                    showOverflowMenu = false
                                    showPeerPicker = true
                                }
                            )
                        }
                        if (messages.isNotEmpty()) {
                            DropdownMenuItem(
                                text = { Text("Clear chat") },
                                onClick = {
                                    showOverflowMenu = false
                                    showClearDialog = true
                                }
                            )
                        }
                    }
                }
            }
        }

        // Connection helper banner when offline
        if (peer != null && !isConnectedToPeer) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF182229))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.BluetoothDisabled,
                        contentDescription = null,
                        tint = Color(0xFF94A3B8),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (isConnectingToPeer) {
                            "Connecting to ${peer.name} over Bluetooth..."
                        } else {
                            "Offline • Connect to ${peer.name} to send messages or media."
                        },
                        color = Color(0xFFCBD5E1),
                        fontSize = 12.sp
                    )
                }
                Spacer(Modifier.width(8.dp))
                if (isConnectingToPeer) {
                    CircularProgressIndicator(
                        color = ChatAccentGreen,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(20.dp)
                    )
                } else {
                    Button(
                        onClick = { viewModel.connectToSelectedPeer() },
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = ChatAccentGreen)
                    ) {
                        Text("Connect", fontSize = 12.sp, color = Color(0xFF020617), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Messages List
        if (messages.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF182229)),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            tint = Color(0xFFFCD34D),
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "Messages and calls are end-to-end encrypted",
                            color = Color(0xFFFDE68A),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Chat, send compressed photos & video clips, or place direct voice/video calls with ${peer?.name ?: "this contact"} over Bluetooth RFCOMM—100% offline with zero servers.",
                            color = Color(0xFF94A3B8),
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item(key = "e2ee_banner") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF182229))
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = null,
                                tint = Color(0xFFFCD34D),
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Messages are end-to-end encrypted over Bluetooth.",
                                color = Color(0xFFFDE68A),
                                fontSize = 11.sp
                            )
                        }
                    }
                }

                items(messages.size, key = { idx -> messages[idx].id }) { index ->
                    val msg = messages[index]
                    val prevMsg = if (index > 0) messages[index - 1] else null
                    val showDateChip = prevMsg == null || !isSameDay(prevMsg.timestampMs, msg.timestampMs)

                    if (showDateChip) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = formatDateDivider(msg.timestampMs),
                                color = Color(0xFF94A3B8),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFF182229))
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    ChatMessageBubble(
                        message = msg,
                        onOpenMedia = { attachment ->
                            activeMediaPreview = attachment
                        }
                    )
                }
            }
        }

        // WhatsApp-style Composer Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(ChatCardBg)
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(26.dp))
                    .background(ChatInputBg)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = draftText,
                    onValueChange = { draftText = it },
                    placeholder = {
                        Text(
                            text = if (canTransmit) "Message" else "Connect to message...",
                            color = Color(0xFF8696A0),
                            fontSize = 14.sp
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = Color.Transparent,
                        unfocusedBorderColor = Color.Transparent,
                        cursorColor = ChatAccentGreen
                    )
                )

                IconButton(
                    onClick = {
                        if (peer == null) {
                            onShowMessage("Pair a contact's device first")
                        } else {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        }
                    },
                    modifier = Modifier.size(38.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.PhotoLibrary,
                        contentDescription = "Pick Photo",
                        tint = Color(0xFF8696A0),
                        modifier = Modifier.size(21.dp)
                    )
                }

                IconButton(
                    onClick = {
                        if (peer == null) {
                            onShowMessage("Pair a contact's device first")
                        } else {
                            showCameraCapture = true
                        }
                    },
                    modifier = Modifier.size(38.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.PhotoCamera,
                        contentDescription = "Capture Camera Media",
                        tint = Color(0xFF8696A0),
                        modifier = Modifier.size(21.dp)
                    )
                }
            }

            Spacer(Modifier.width(8.dp))

            IconButton(
                onClick = {
                    val textToSend = draftText.trim()
                    if (textToSend.isNotEmpty()) {
                        coroutineScope.launch {
                            val ok = viewModel.sendText(textToSend)
                            if (ok) draftText = ""
                        }
                    }
                },
                enabled = canTransmit && draftText.isNotBlank(),
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(if (canTransmit && draftText.isNotBlank()) ChatAccentGreen else ChatInputBg)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Send,
                    contentDescription = "Send Message",
                    tint = if (canTransmit && draftText.isNotBlank()) Color.White else Color(0xFF64748B)
                )
            }
        }
    }

    if (showContactInfo && peer != null) {
        WhatsAppContactInfoDialog(
            displayName = peer.name.ifBlank { peer.address },
            address = peer.address,
            isConnected = isConnectedToPeer,
            isConnecting = isConnectingToPeer,
            isEncrypted = isEncryptedSessionReady,
            isVerified = selectedContact?.isVerified == true || (isConnectedToPeer && isPeerAuthorized),
            isAutoConnectEnabled = selectedContact?.isAutoConnectEnabled == true,
            messageCount = messages.size,
            onDismiss = { showContactInfo = false },
            onVoiceCall = {
                showContactInfo = false
                viewModel.startVoiceCallWithSelected()
            },
            onVideoCall = {
                showContactInfo = false
                viewModel.startVideoCallWithSelected()
            },
            onToggleConnection = {
                if (isConnectedToPeer) {
                    viewModel.disconnectPeer()
                } else {
                    viewModel.connectToSelectedPeer()
                }
            },
            onVerifyPeer = {
                viewModel.verifyCurrentPeer()
                onShowMessage("Contact verified and trusted")
            },
            onToggleAutoConnect = { enabled ->
                viewModel.setDeviceAutoConnectEnabled(peer.address, enabled)
            },
            onClearChat = {
                showContactInfo = false
                showClearDialog = true
            }
        )
    }

    if (showPeerPicker) {
        AlertDialog(
            onDismissRequest = { showPeerPicker = false },
            title = { Text("Switch Contact") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    contacts.forEach { contact ->
                        val device = contact.device
                        val unread = unreadCounts[device.address] ?: 0
                        val selected = selectedPeer?.address == device.address
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (selected) ChatAccentGreen.copy(alpha = 0.2f)
                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                )
                                .clickable {
                                    viewModel.selectPeer(device)
                                    showPeerPicker = false
                                }
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                ContactAvatar(
                                    displayName = contact.displayName,
                                    address = device.address,
                                    isConnected = contact.isConnected,
                                    isConnecting = contact.isConnecting,
                                    size = 38.dp
                                )
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = contact.displayName,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = contact.lastMessagePreview,
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (unread > 0) {
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(ChatEmerald)
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text("$unread", color = Color(0xFF020617), fontWeight = FontWeight.Bold, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showPeerPicker = false }) { Text("Close") }
            }
        )
    }

    if (showClearDialog && peer != null) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("Clear Chat History") },
            text = { Text("Delete all messages and cached media files exchanged with ${peer.name}?") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.clearCurrentChat()
                        showClearDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ChatRed)
                ) {
                    Text("Clear")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showClearDialog = false }) { Text("Cancel") }
            }
        )
    }

    val mediaToOpen = activeMediaPreview
    if (mediaToOpen != null && !mediaToOpen.localFilePath.isNullOrBlank()) {
        FullscreenMediaDialog(
            attachment = mediaToOpen,
            onDismiss = { activeMediaPreview = null }
        )
    }
}

@Composable
private fun WhatsAppContactInfoDialog(
    displayName: String,
    address: String,
    isConnected: Boolean,
    isConnecting: Boolean,
    isEncrypted: Boolean,
    isVerified: Boolean,
    isAutoConnectEnabled: Boolean,
    messageCount: Int,
    onDismiss: () -> Unit,
    onVoiceCall: () -> Unit,
    onVideoCall: () -> Unit,
    onToggleConnection: () -> Unit,
    onVerifyPeer: () -> Unit,
    onToggleAutoConnect: (Boolean) -> Unit,
    onClearChat: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF111B21)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Contact info",
                        color = Color(0xFF8696A0),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
                    }
                }

                Spacer(Modifier.height(8.dp))

                ContactAvatar(
                    displayName = displayName,
                    address = address,
                    isConnected = isConnected,
                    isConnecting = isConnecting,
                    size = 76.dp,
                    borderColor = Color(0xFF111B21)
                )

                Spacer(Modifier.height(12.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = displayName,
                        color = Color.White,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (isVerified) {
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.Default.VerifiedUser,
                            contentDescription = "Verified",
                            tint = ChatEmerald,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Text(
                    text = address,
                    color = Color(0xFF8696A0),
                    fontSize = 12.sp
                )

                Spacer(Modifier.height(4.dp))

                Text(
                    text = when {
                        isConnected && isEncrypted -> "Connected • End-to-End Encrypted"
                        isConnected -> "Connected • Handshaking E2EE"
                        isConnecting -> "Connecting via Bluetooth..."
                        else -> "Paired Bluetooth Contact (Offline)"
                    },
                    color = if (isConnected) ChatEmerald else Color(0xFF94A3B8),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )

                Spacer(Modifier.height(16.dp))

                // WhatsApp-style quick action tiles
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ContactQuickActionTile(
                        icon = Icons.Default.Call,
                        label = "Audio",
                        tint = ChatAccentGreen,
                        onClick = onVoiceCall,
                        modifier = Modifier.weight(1f)
                    )
                    ContactQuickActionTile(
                        icon = Icons.Default.Videocam,
                        label = "Video",
                        tint = ChatCyan,
                        onClick = onVideoCall,
                        modifier = Modifier.weight(1f)
                    )
                    ContactQuickActionTile(
                        icon = if (isConnected) Icons.Default.BluetoothDisabled else Icons.Default.BluetoothConnected,
                        label = if (isConnected) "Disconnect" else "Connect",
                        tint = if (isConnected) ChatAmber else ChatEmerald,
                        onClick = onToggleConnection,
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(Modifier.height(16.dp))
                HorizontalDivider(color = Color(0xFF233138))
                Spacer(Modifier.height(12.dp))

                // Auto-connect row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = "Auto-connect",
                            color = Color.White,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Automatically connect when nearby",
                            color = Color(0xFF8696A0),
                            fontSize = 11.sp
                        )
                    }
                    Switch(
                        checked = isAutoConnectEnabled,
                        onCheckedChange = onToggleAutoConnect
                    )
                }

                Spacer(Modifier.height(10.dp))

                // Encryption & verification row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF182229))
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (isVerified) Icons.Default.VerifiedUser else Icons.Default.Lock,
                            contentDescription = null,
                            tint = if (isVerified) ChatEmerald else Color(0xFFFCD34D),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = if (isVerified) "Verified & Encrypted" else "Encryption",
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "ECDH P-256 + AES-256-GCM",
                                color = Color(0xFF8696A0),
                                fontSize = 11.sp
                            )
                        }
                    }
                    if (isConnected && !isVerified) {
                        TextButton(onClick = onVerifyPeer) {
                            Text("Trust", color = ChatEmerald, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                if (messageCount > 0) {
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = onClearChat,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = ChatRed)
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteSweep,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Clear Chat ($messageCount messages)")
                    }
                }
            }
        }
    }
}

@Composable
private fun ContactQuickActionTile(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFF182229),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = label,
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}

private fun isSameDay(ts1: Long, ts2: Long): Boolean {
    val c1 = Calendar.getInstance().apply { timeInMillis = ts1 }
    val c2 = Calendar.getInstance().apply { timeInMillis = ts2 }
    return c1.get(Calendar.YEAR) == c2.get(Calendar.YEAR) &&
        c1.get(Calendar.DAY_OF_YEAR) == c2.get(Calendar.DAY_OF_YEAR)
}

private fun formatDateDivider(timestampMs: Long): String {
    val nowMs = System.currentTimeMillis()
    val yesterdayMs = nowMs - 86_400_000L
    return when {
        isSameDay(timestampMs, nowMs) -> "Today"
        isSameDay(timestampMs, yesterdayMs) -> "Yesterday"
        else -> SimpleDateFormat("MMMM d, yyyy", Locale.getDefault()).format(Date(timestampMs))
    }
}

@Composable
private fun ChatMessageBubble(
    message: ChatMessage,
    onOpenMedia: (ChatMediaAttachment) -> Unit
) {
    val alignment = if (message.isOutgoing) Alignment.CenterEnd else Alignment.CenterStart
    val bubbleColor = if (message.isOutgoing) ChatBubbleOutgoing else ChatBubbleIncoming
    val timeText = remember(message.timestampMs) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(message.timestampMs))
    }

    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = alignment
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 295.dp)
                .clip(
                    RoundedCornerShape(
                        topStart = 16.dp,
                        topEnd = 16.dp,
                        bottomStart = if (message.isOutgoing) 16.dp else 4.dp,
                        bottomEnd = if (message.isOutgoing) 4.dp else 16.dp
                    )
                )
                .background(bubbleColor)
                .padding(10.dp)
        ) {
            val media = message.media
            if (media != null) {
                MediaAttachmentPreview(
                    media = media,
                    transferState = message.transferState,
                    onClick = {
                        if (media.localFilePath != null &&
                            message.transferState != ChatTransferState.RECEIVING
                        ) {
                            onOpenMedia(media)
                        }
                    }
                )
                if (message.text.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                }
            }

            if (message.text.isNotBlank()) {
                Text(
                    text = message.text,
                    color = Color.White,
                    fontSize = 14.sp
                )
            }

            if (message.transferState == ChatTransferState.SENDING ||
                message.transferState == ChatTransferState.RECEIVING
            ) {
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { message.transferProgress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = ChatCyan,
                    trackColor = Color.White.copy(alpha = 0.2f)
                )
                Spacer(Modifier.height(2.dp))
                val pct = (message.transferProgress * 100).toInt().coerceIn(0, 100)
                Text(
                    text = if (message.transferState == ChatTransferState.SENDING) {
                        "Encrypting & sending $pct%..."
                    } else {
                        "Receiving $pct%..."
                    },
                    color = Color(0xFFE0F2FE),
                    fontSize = 10.sp
                )
            }

            if (message.transferState == ChatTransferState.FAILED && !message.errorMessage.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = message.errorMessage!!,
                    color = Color(0xFFFCA5A5),
                    fontSize = 11.sp
                )
            }

            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.align(Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = timeText,
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = 10.sp
                )
                if (message.isOutgoing) {
                    val (icon, tint) = when (message.transferState) {
                        ChatTransferState.DELIVERED -> Icons.Default.DoneAll to ChatCyan
                        ChatTransferState.SENT -> Icons.Default.Check to Color.White.copy(alpha = 0.85f)
                        ChatTransferState.FAILED -> Icons.Default.ErrorOutline to Color(0xFFFCA5A5)
                        else -> Icons.Default.Check to Color.White.copy(alpha = 0.45f)
                    }
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun MediaAttachmentPreview(
    media: ChatMediaAttachment,
    transferState: ChatTransferState,
    onClick: () -> Unit
) {
    val filePath = media.localFilePath
    val thumbnail by produceState<Bitmap?>(initialValue = null, key1 = filePath, key2 = transferState) {
        value = if (filePath.isNullOrBlank() || !File(filePath).exists()) {
            null
        } else {
            withContext(Dispatchers.IO) {
                if (media.mediaType == ChatMediaType.IMAGE) {
                    decodeScaledThumbnail(filePath, 640)
                } else {
                    extractVideoThumbnail(filePath)
                }
            }
        }
    }

    val savedPct = if (media.originalSizeBytes > media.optimizedSizeBytes && media.originalSizeBytes > 0) {
        (((media.originalSizeBytes - media.optimizedSizeBytes).toDouble() / media.originalSizeBytes) * 100).toInt()
    } else 0

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF0F172A))
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 140.dp, max = 230.dp),
            contentAlignment = Alignment.Center
        ) {
            val bmp = thumbnail
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = if (media.mediaType == ChatMediaType.VIDEO) "Video Clip" else "Photo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(24.dp)
                ) {
                    if (transferState == ChatTransferState.RECEIVING) {
                        CircularProgressIndicator(color = ChatCyan, modifier = Modifier.size(28.dp))
                    } else {
                        Icon(
                            imageVector = if (media.mediaType == ChatMediaType.VIDEO) Icons.Default.Videocam else Icons.Default.PhotoCamera,
                            contentDescription = null,
                            tint = ChatCyan,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }
            }

            if (media.mediaType == ChatMediaType.VIDEO && filePath != null) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.65f))
                        .border(1.5.dp, Color.White, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = "Play Video",
                        tint = Color.White,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val kindLabel = if (media.mediaType == ChatMediaType.VIDEO) {
                val secs = ((media.durationMs + 500L) / 1000L).coerceAtLeast(1L)
                "Video ${secs}s"
            } else {
                "${media.width}×${media.height}"
            }
            Text(
                text = kindLabel,
                color = Color(0xFF94A3B8),
                fontSize = 10.sp
            )
            Text(
                text = if (savedPct > 0) {
                    "${MediaOptimizer.formatBytes(media.optimizedSizeBytes)} (-$savedPct%)"
                } else {
                    MediaOptimizer.formatBytes(media.optimizedSizeBytes)
                },
                color = ChatCyan,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun FullscreenMediaDialog(
    attachment: ChatMediaAttachment,
    onDismiss: () -> Unit
) {
    val filePath = attachment.localFilePath ?: return
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            if (attachment.mediaType == ChatMediaType.IMAGE) {
                var scale by remember { mutableFloatStateOf(1f) }
                var offset by remember { mutableStateOf(Offset.Zero) }

                val fullBitmap by produceState<Bitmap?>(initialValue = null, key1 = filePath) {
                    value = withContext(Dispatchers.IO) {
                        BitmapFactory.decodeFile(filePath)
                    }
                }
                val bmp = fullBitmap
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Full Image",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                detectTransformGestures { _, pan, zoom, _ ->
                                    val newScale = (scale * zoom).coerceIn(1f, 4f)
                                    scale = newScale
                                    offset = if (newScale > 1f) offset + pan else Offset.Zero
                                }
                            }
                            .graphicsLayer(
                                scaleX = scale,
                                scaleY = scale,
                                translationX = offset.x,
                                translationY = offset.y
                            )
                    )
                }
            } else {
                AndroidView(
                    factory = { ctx ->
                        VideoView(ctx).apply {
                            val controller = MediaController(ctx)
                            controller.setAnchorView(this)
                            setMediaController(controller)
                            setVideoPath(filePath)
                            setOnPreparedListener { it.start() }
                        }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .align(Alignment.Center)
                )
            }

            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(14.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.65f))
            ) {
                Icon(Icons.Default.Close, contentDescription = "Close Media", tint = Color.White)
            }
        }
    }
}

private fun decodeScaledThumbnail(path: String, maxDim: Int): Bitmap? {
    return runCatching {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, opts)
        val maxSide = max(opts.outWidth, opts.outHeight).coerceAtLeast(1)
        var sample = 1
        while (maxSide / (sample * 2) >= maxDim) {
            sample *= 2
        }
        BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
    }.getOrNull()
}

private fun extractVideoThumbnail(path: String): Bitmap? {
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(path)
        retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
    } catch (_: Exception) {
        null
    } finally {
        runCatching { retriever.release() }
    }
}
