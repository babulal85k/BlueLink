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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.BluetoothDisabled
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Lock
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bluelink.voice.common.BluetoothConnectionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max

private val ChatBgTop = Color(0xFF060B16)
private val ChatBgBottom = Color(0xFF020617)
private val ChatCardBg = Color(0xFF0F172A)
private val ChatBubbleIncoming = Color(0xFF1E293B)
private val ChatBubbleOutgoing = Color(0xFF0369A1)
private val ChatCyan = Color(0xFF38BDF8)
private val ChatEmerald = Color(0xFF10B981)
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
    val pairedDevices by viewModel.pairedDevices.collectAsStateWithLifecycle()
    val connectionState by viewModel.connectionState.collectAsStateWithLifecycle()
    val isEncryptedSessionReady by viewModel.isEncryptedSessionReady.collectAsStateWithLifecycle()
    val isPeerAuthorized by viewModel.isPeerAuthorized.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val unreadCounts by viewModel.unreadCounts.collectAsStateWithLifecycle()

    var draftText by remember { mutableStateOf("") }
    var showCameraCapture by remember { mutableStateOf(false) }
    var showPeerPicker by remember { mutableStateOf(false) }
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
            else -> onBack()
        }
    }

    if (showCameraCapture) {
        CameraCaptureScreen(
            peerName = selectedPeer?.name ?: "Friend",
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
            peerName = selectedPeer?.name ?: "Friend",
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
    val canTransmit = isConnectedToPeer && isEncryptedSessionReady

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(ChatBgTop, ChatBgBottom)))
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        // Top Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(ChatCardBg)
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = Color.White
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable(enabled = pairedDevices.size > 1) { showPeerPicker = true }
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = peer?.name ?: "No Paired Friends",
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (pairedDevices.size > 1) {
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.Default.People,
                            contentDescription = "Switch Friend",
                            tint = ChatCyan,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (isConnectedToPeer) Icons.Default.BluetoothConnected else Icons.Default.BluetoothDisabled,
                        contentDescription = null,
                        tint = when {
                            canTransmit -> ChatEmerald
                            isConnectedToPeer -> ChatAmber
                            else -> Color(0xFF94A3B8)
                        },
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = when {
                            canTransmit -> "E2EE Encrypted • RFCOMM Ready"
                            isConnectedToPeer -> "Handshaking E2EE..."
                            connectionState is BluetoothConnectionState.Connecting -> "Connecting Bluetooth..."
                            else -> "Offline • Tap Connect below"
                        },
                        color = when {
                            canTransmit -> ChatEmerald
                            isConnectedToPeer -> ChatAmber
                            else -> Color(0xFF94A3B8)
                        },
                        fontSize = 11.sp
                    )
                }
            }

            if (isConnectedToPeer) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            if (isPeerAuthorized) ChatEmerald.copy(alpha = 0.16f)
                            else ChatAmber.copy(alpha = 0.16f)
                        )
                        .clickable {
                            if (!isPeerAuthorized) {
                                viewModel.verifyCurrentPeer()
                                onShowMessage("Peer verified and trusted")
                            }
                        }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (isPeerAuthorized) Icons.Default.VerifiedUser else Icons.Default.Shield,
                        contentDescription = null,
                        tint = if (isPeerAuthorized) ChatEmerald else ChatAmber,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (isPeerAuthorized) "Verified" else "Trust",
                        color = if (isPeerAuthorized) ChatEmerald else ChatAmber,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            if (messages.isNotEmpty()) {
                IconButton(onClick = { showClearDialog = true }) {
                    Icon(
                        imageVector = Icons.Default.DeleteSweep,
                        contentDescription = "Clear Chat",
                        tint = Color(0xFF94A3B8)
                    )
                }
            }
        }

        // Connection helper banner when offline
        if (peer != null && !isConnectedToPeer) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF1E293B))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Connect to ${peer.name} over Bluetooth to chat or send camera media.",
                    color = Color(0xFFCBD5E1),
                    fontSize = 12.sp,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = { viewModel.connectToSelectedPeer() },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ChatCyan)
                ) {
                    Text("Connect", fontSize = 12.sp, color = Color(0xFF020617), fontWeight = FontWeight.Bold)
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
                    colors = CardDefaults.cardColors(containerColor = ChatCardBg),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            tint = ChatCyan,
                            modifier = Modifier.size(38.dp)
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "Offline E2EE Chat & Camera Sharing",
                            color = Color.White,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Send texts, WebP-compressed camera photos, and lightweight 650 kbps video clips directly over Bluetooth RFCOMM with AES-256-GCM encryption—no cellular or internet needed.",
                            color = Color(0xFF94A3B8),
                            fontSize = 13.sp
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
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(messages, key = { it.id }) { msg ->
                    ChatMessageBubble(
                        message = msg,
                        onOpenMedia = { attachment ->
                            activeMediaPreview = attachment
                        }
                    )
                }
            }
        }

        // Composer Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(ChatCardBg)
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = {
                    if (peer == null) {
                        onShowMessage("Pair a friend's device first")
                    } else {
                        showCameraCapture = true
                    }
                },
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(ChatCyan.copy(alpha = 0.18f))
            ) {
                Icon(
                    imageVector = Icons.Default.PhotoCamera,
                    contentDescription = "Capture Camera Media",
                    tint = ChatCyan
                )
            }

            Spacer(Modifier.width(6.dp))

            IconButton(
                onClick = {
                    if (peer == null) {
                        onShowMessage("Pair a friend's device first")
                    } else {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    }
                },
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF1E293B))
            ) {
                Icon(
                    imageVector = Icons.Default.PhotoLibrary,
                    contentDescription = "Pick Photo",
                    tint = Color(0xFFCBD5E1)
                )
            }

            Spacer(Modifier.width(8.dp))

            OutlinedTextField(
                value = draftText,
                onValueChange = { draftText = it },
                placeholder = {
                    Text(
                        text = if (canTransmit) "Encrypted message..." else "Connect Bluetooth to send...",
                        color = Color(0xFF64748B),
                        fontSize = 13.sp
                    )
                },
                singleLine = true,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(24.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedBorderColor = ChatCyan,
                    unfocusedBorderColor = Color(0xFF334155)
                )
            )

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
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(if (canTransmit && draftText.isNotBlank()) ChatCyan else Color(0xFF1E293B))
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Send,
                    contentDescription = "Send Message",
                    tint = if (canTransmit && draftText.isNotBlank()) Color(0xFF020617) else Color(0xFF64748B)
                )
            }
        }
    }

    if (showPeerPicker) {
        AlertDialog(
            onDismissRequest = { showPeerPicker = false },
            title = { Text("Select Chat Friend") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    pairedDevices.forEach { device ->
                        val unread = unreadCounts[device.address] ?: 0
                        val selected = selectedPeer?.address == device.address
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (selected) ChatCyan.copy(alpha = 0.18f)
                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                )
                                .clickable {
                                    viewModel.selectPeer(device)
                                    showPeerPicker = false
                                }
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(device.name, fontWeight = FontWeight.SemiBold)
                                Text(device.address, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (unread > 0) {
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(ChatCyan)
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
                        ChatTransferState.DELIVERED -> Icons.Default.DoneAll to Color(0xFF6EE7B7)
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
