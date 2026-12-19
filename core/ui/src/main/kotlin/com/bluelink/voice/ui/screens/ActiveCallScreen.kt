package com.bluelink.voice.ui.screens

import android.Manifest
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material.icons.filled.VolumeDown
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bluelink.voice.calling.CallMode
import com.bluelink.voice.calling.PttState
import com.bluelink.voice.common.CallState
import com.bluelink.voice.common.CallStatistics
import com.bluelink.voice.permissions.PermissionManager
import com.bluelink.voice.ui.components.AudioVisualizer
import com.bluelink.voice.video.AssembledVideoFrame
import com.bluelink.voice.video.LocalVideoCameraPreview
import com.bluelink.voice.video.decodeRemoteVideoBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
fun ActiveCallScreen(
    callState: CallState.InCall,
    callStatistics: CallStatistics,
    callMode: CallMode = CallMode.FULL_DUPLEX,
    pttState: PttState = PttState.IDLE,
    onMuteToggle: () -> Unit,
    onSpeakerToggle: () -> Unit,
    onEndCall: () -> Unit,
    onPttPress: () -> Unit = {},
    onPttRelease: () -> Unit = {},
    onOpenFind: () -> Unit = {},
    onOpenChat: () -> Unit = {},
    onToggleVideo: () -> Unit = {},
    onSwitchCamera: () -> Unit = {},
    incomingVideoFrames: SharedFlow<AssembledVideoFrame>? = null,
    onSendVideoFrame: (width: Int, height: Int, rotationDegrees: Int, encodedBytes: ByteArray) -> Boolean = { _, _, _, _ -> false },
    isVideoBackpressured: () -> Boolean = { false },
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var hasCameraPermission by remember {
        mutableStateOf(PermissionManager.hasCameraPermission(context))
    }
    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted || PermissionManager.hasCameraPermission(context)
    }

    LaunchedEffect(callState.isLocalVideoEnabled) {
        if (callState.isLocalVideoEnabled && !PermissionManager.hasCameraPermission(context)) {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        } else {
            hasCameraPermission = PermissionManager.hasCameraPermission(context)
        }
    }

    var remoteBitmap by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(incomingVideoFrames, callState.isRemoteVideoEnabled) {
        if (!callState.isRemoteVideoEnabled) {
            remoteBitmap = null
            return@LaunchedEffect
        }
        incomingVideoFrames?.collect { frame ->
            val decoded = withContext(Dispatchers.Default) {
                decodeRemoteVideoBitmap(frame)
            }
            if (decoded != null) {
                remoteBitmap = decoded
            }
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseScale"
    )

    val minutes = callStatistics.callDurationSeconds / 60
    val seconds = callStatistics.callDurationSeconds % 60
    val durationText = String.format(Locale.US, "%02d:%02d", minutes, seconds)

    val isVideoActive = callState.isLocalVideoEnabled || callState.isRemoteVideoEnabled

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF0F172A),
                        Color(0xFF020617)
                    )
                )
            )
    ) {
        // Full-bleed Remote Video Stage when Video Call is active
        if (isVideoActive) {
            val bmp = remoteBitmap
            if (callState.isRemoteVideoEnabled && bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Remote Video Stream",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Black.copy(alpha = 0.65f),
                                    Color.Transparent,
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.78f)
                                )
                            )
                        )
                )
            } else {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(110.dp)
                                .scale(pulseScale)
                                .clip(CircleShape)
                                .background(Color(0xFF1E293B))
                                .border(2.dp, Color(0xFF38BDF8), CircleShape)
                        ) {
                            Icon(
                                imageVector = if (callState.isRemoteVideoEnabled) Icons.Default.Videocam else Icons.Default.VideocamOff,
                                contentDescription = null,
                                tint = Color(0xFF38BDF8),
                                modifier = Modifier.size(48.dp)
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = if (callState.isRemoteVideoEnabled) {
                                "Waiting for ${callState.device.name}'s video..."
                            } else {
                                "${callState.device.name}'s camera is off"
                            },
                            color = Color(0xFFCBD5E1),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }

            // Local CameraX Picture-in-Picture Preview (Top-Right)
            if (callState.isLocalVideoEnabled) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(top = 84.dp, end = 14.dp)
                        .size(width = 112.dp, height = 154.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .border(2.dp, Color(0xFF38BDF8), RoundedCornerShape(16.dp))
                        .background(Color(0xFF0F172A))
                        .clickable {
                            if (hasCameraPermission) {
                                onSwitchCamera()
                            } else {
                                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                            }
                        }
                ) {
                    if (hasCameraPermission) {
                        LocalVideoCameraPreview(
                            useFrontCamera = callState.isFrontCamera,
                            isStreamingActive = callState.isLocalVideoEnabled,
                            onEncodedFrame = onSendVideoFrame,
                            isTransportBusy = isVideoBackpressured,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(6.dp)
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.6f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Cameraswitch,
                                contentDescription = "Switch Camera",
                                tint = Color.White,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.PhotoCamera,
                                contentDescription = null,
                                tint = Color(0xFF38BDF8),
                                modifier = Modifier.size(26.dp)
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Tap to allow camera",
                                color = Color.White,
                                fontSize = 10.sp,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Header: Call status & duration
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(top = 6.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = null,
                        tint = Color(0xFF10B981),
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isVideoActive) "BLUETOOTH VIDEO CALL" else "E2EE ENCRYPTED CALL",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isVideoActive) Color(0xFF38BDF8) else Color(0xFF10B981),
                        letterSpacing = 2.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = callState.device.name.ifBlank { "Bluetooth Device" },
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )

                if (!isVideoActive) {
                    Text(
                        text = callState.device.address,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.5f),
                        fontSize = 12.sp
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(Color.Black.copy(alpha = 0.45f))
                            .padding(horizontal = 14.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = durationText,
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(
                                if (callMode == CallMode.PUSH_TO_TALK) Color(0xFFF59E0B).copy(alpha = 0.25f)
                                else Color(0xFF38BDF8).copy(alpha = 0.22f)
                            )
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = if (isVideoActive) {
                                "${callStatistics.remoteVideoFps} fps • Opus"
                            } else if (callMode == CallMode.PUSH_TO_TALK) {
                                "PUSH-TO-TALK"
                            } else {
                                "FULL-DUPLEX"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (callMode == CallMode.PUSH_TO_TALK) Color(0xFFFBBF24) else Color(0xFF38BDF8),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onOpenFind,
                        shape = RoundedCornerShape(20.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Explore,
                            contentDescription = null,
                            tint = Color(0xFF38BDF8),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Find Peer",
                            color = Color(0xFF38BDF8),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    OutlinedButton(
                        onClick = onOpenChat,
                        shape = RoundedCornerShape(20.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Chat,
                            contentDescription = null,
                            tint = Color(0xFF6EE7B7),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Chat & Photo",
                            color = Color(0xFF6EE7B7),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            // Middle: Animated Caller Avatar + Audio Visualizer (Voice-only mode)
            if (!isVideoActive) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(vertical = 12.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(130.dp)
                            .scale(pulseScale)
                            .clip(CircleShape)
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(
                                        Color(0xFF1E3A8A).copy(alpha = 0.7f),
                                        Color(0xFF0F172A).copy(alpha = 0.3f)
                                    )
                                )
                            )
                            .border(
                                width = 2.dp,
                                color = if (callStatistics.remoteAudioLevel > 0.05f) Color(0xFF38BDF8) else Color.White.copy(alpha = 0.2f),
                                shape = CircleShape
                            )
                    ) {
                        Icon(
                            imageVector = Icons.Default.Person,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(68.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(20.dp))

                    Text(
                        text = when {
                            pttState == PttState.REMOTE_TALKING -> "Remote party speaking..."
                            callStatistics.remoteAudioLevel > 0.05f -> "Remote speaking..."
                            else -> "Direct RFCOMM Channel Active"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.6f)
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    AudioVisualizer(
                        level = callStatistics.remoteAudioLevel,
                        barColor = Color(0xFF38BDF8),
                        modifier = Modifier.fillMaxWidth(0.8f)
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.07f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Opus HD 16kHz",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF4ADE80),
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "•",
                                color = Color.White.copy(alpha = 0.4f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Tx: ${callStatistics.packetsSent} / Rx: ${callStatistics.packetsReceived}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.7f)
                            )
                        }
                    }
                }
            } else {
                Spacer(Modifier.weight(1f))
            }

            // Bottom Controls Bar
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(bottom = 10.dp)
            ) {
                if (callMode == CallMode.PUSH_TO_TALK) {
                    val pttButtonColor = when (pttState) {
                        PttState.LOCAL_TALKING -> Color(0xFF10B981)
                        PttState.REMOTE_TALKING -> Color(0xFFF59E0B)
                        PttState.IDLE -> Color(0xFF3B82F6)
                    }

                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth(0.85f)
                            .height(60.dp)
                            .clip(RoundedCornerShape(30.dp))
                            .background(pttButtonColor)
                            .border(2.dp, Color.White.copy(alpha = 0.4f), RoundedCornerShape(30.dp))
                            .pointerInput(Unit) {
                                detectTapGestures(
                                    onPress = {
                                        onPttPress()
                                        tryAwaitRelease()
                                        onPttRelease()
                                    }
                                )
                            }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Radio,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = when (pttState) {
                                    PttState.LOCAL_TALKING -> "TRANSMITTING (SPEAK NOW)"
                                    PttState.REMOTE_TALKING -> "REMOTE SPEAKING..."
                                    PttState.IDLE -> "HOLD TO SPEAK (PTT)"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                letterSpacing = 1.sp
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                } else if (!isVideoActive) {
                    if (callState.isMuted) {
                        Text(
                            text = "Microphone Muted",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFF87171)
                        )
                    } else {
                        AudioVisualizer(
                            level = callStatistics.localAudioLevel,
                            barColor = Color(0xFF4ADE80),
                            maxHeight = 24.dp,
                            barCount = 10,
                            modifier = Modifier.fillMaxWidth(0.4f)
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                }

                if (callState.isLocalVideoEnabled && !hasCameraPermission) {
                    Button(
                        onClick = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) },
                        modifier = Modifier.padding(bottom = 10.dp)
                    ) {
                        Text("Allow Camera for Video Call")
                    }
                }

                // Action Buttons: Video, Flip (if active), Mute, End Call, Speaker
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Video Toggle Button (Start/Stop Camera mid-call)
                    IconButton(
                        onClick = onToggleVideo,
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = if (callState.isLocalVideoEnabled) Color(0xFF38BDF8) else Color.White.copy(alpha = 0.16f),
                            contentColor = if (callState.isLocalVideoEnabled) Color(0xFF0F172A) else Color.White
                        ),
                        modifier = Modifier.size(54.dp)
                    ) {
                        Icon(
                            imageVector = if (callState.isLocalVideoEnabled) Icons.Default.Videocam else Icons.Default.VideocamOff,
                            contentDescription = if (callState.isLocalVideoEnabled) "Turn Video Off" else "Turn Video On",
                            modifier = Modifier.size(26.dp)
                        )
                    }

                    // Mute Button
                    IconButton(
                        onClick = onMuteToggle,
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = if (callState.isMuted) Color(0xFFEF4444) else Color.White.copy(alpha = 0.16f),
                            contentColor = Color.White
                        ),
                        modifier = Modifier.size(54.dp)
                    ) {
                        Icon(
                            imageVector = if (callState.isMuted) Icons.Default.MicOff else Icons.Default.Mic,
                            contentDescription = if (callState.isMuted) "Unmute" else "Mute",
                            modifier = Modifier.size(26.dp)
                        )
                    }

                    // End Call Button
                    IconButton(
                        onClick = onEndCall,
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = Color(0xFFDC2626),
                            contentColor = Color.White
                        ),
                        modifier = Modifier.size(66.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CallEnd,
                            contentDescription = "End Call",
                            modifier = Modifier.size(34.dp)
                        )
                    }

                    // Speaker Button
                    IconButton(
                        onClick = onSpeakerToggle,
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = if (callState.isSpeakerOn) Color(0xFF38BDF8) else Color.White.copy(alpha = 0.16f),
                            contentColor = if (callState.isSpeakerOn) Color(0xFF0F172A) else Color.White
                        ),
                        modifier = Modifier.size(54.dp)
                    ) {
                        Icon(
                            imageVector = if (callState.isSpeakerOn) Icons.Default.VolumeUp else Icons.Default.VolumeDown,
                            contentDescription = if (callState.isSpeakerOn) "Earpiece" else "Speaker",
                            modifier = Modifier.size(26.dp)
                        )
                    }

                    // Switch Camera Button when video is active
                    if (callState.isLocalVideoEnabled) {
                        IconButton(
                            onClick = onSwitchCamera,
                            colors = IconButtonDefaults.iconButtonColors(
                                containerColor = Color.White.copy(alpha = 0.16f),
                                contentColor = Color.White
                            ),
                            modifier = Modifier.size(54.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Cameraswitch,
                                contentDescription = "Switch Camera",
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
