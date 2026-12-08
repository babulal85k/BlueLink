package com.bluelink.voice.wear.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.AmbientMode
import androidx.wear.compose.foundation.LocalAmbientModeManager
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.FilledIconButton
import androidx.wear.compose.material3.FilledTonalIconButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.LinearProgressIndicator
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.ui.tooling.preview.WearPreviewDevices
import androidx.wear.compose.ui.tooling.preview.WearPreviewFontScales
import com.bluelink.voice.calling.CallMode
import com.bluelink.voice.calling.PttState
import com.bluelink.voice.common.BluetoothDeviceModel
import com.bluelink.voice.common.CallState
import com.bluelink.voice.common.CallStatistics
import com.bluelink.voice.video.AssembledVideoFrame
import com.bluelink.voice.wear.theme.BlueLinkWearTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
fun WearIncomingCallScreen(
    callState: CallState.Incoming,
    onAccept: () -> Unit,
    onReject: () -> Unit
) {
    ScreenScaffold { contentPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceEvenly
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    if (callState.isVideoCall) {
                        Icon(
                            imageVector = Icons.Default.Videocam,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                    }
                    Text(
                        text = if (callState.isVideoCall) "INCOMING VIDEO" else "INCOMING CALL",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (callState.isVideoCall) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.tertiary
                        }
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = callState.device.name.ifBlank { "Bluetooth Caller" },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = if (callState.isVideoCall) "Live RFCOMM Video" else "Direct RFCOMM",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledIconButton(
                    onClick = onReject,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Icon(
                        imageVector = Icons.Default.CallEnd,
                        contentDescription = "Decline"
                    )
                }

                FilledIconButton(
                    onClick = onAccept,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = if (callState.isVideoCall) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.tertiary
                        },
                        contentColor = if (callState.isVideoCall) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onTertiary
                        }
                    )
                ) {
                    Icon(
                        imageVector = if (callState.isVideoCall) Icons.Default.Videocam else Icons.Default.Call,
                        contentDescription = "Accept"
                    )
                }
            }
        }
    }
}

@Composable
fun WearOutgoingCallScreen(
    callState: CallState.Outgoing,
    onCancel: () -> Unit
) {
    ScreenScaffold { contentPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(28.dp),
                    strokeWidth = 3.dp
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    if (callState.isVideoCall) {
                        Icon(
                            imageVector = Icons.Default.Videocam,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                    }
                    Text(
                        text = if (callState.isVideoCall) "Video Calling..." else "Calling...",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = callState.device.name.ifBlank { "Bluetooth Device" },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }
            EdgeButton(
                onClick = onCancel,
                buttonSize = EdgeButtonSize.Medium,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                )
            ) {
                Icon(
                    imageVector = Icons.Default.CallEnd,
                    contentDescription = "Cancel Call",
                    modifier = Modifier.size(ButtonDefaults.IconSize)
                )
            }
        }
    }
}

@Composable
fun WearActiveCallScreen(
    callState: CallState.InCall,
    callStatistics: CallStatistics,
    callMode: CallMode,
    pttState: PttState,
    onMuteToggle: () -> Unit,
    onSpeakerToggle: () -> Unit,
    onEndCall: () -> Unit,
    onPttPress: () -> Unit,
    onPttRelease: () -> Unit,
    incomingVideoFrames: SharedFlow<AssembledVideoFrame> = remember { MutableSharedFlow() }
) {
    val ambientMode = LocalAmbientModeManager.current?.currentAmbientMode
    val isAmbient = ambientMode is AmbientMode.Ambient

    val minutes = callStatistics.callDurationSeconds / 60
    val seconds = callStatistics.callDurationSeconds % 60
    val durationText = String.format(Locale.US, "%02d:%02d", minutes, seconds)

    val isVideoCallActive = callState.isVideoCall || callState.isRemoteVideoEnabled
    var remoteImageBitmap by remember { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(incomingVideoFrames) {
        incomingVideoFrames.collect { frame ->
            val decoded = withContext(Dispatchers.Default) {
                decodeWearVideoBitmap(frame)?.asImageBitmap()
            }
            if (decoded != null) {
                remoteImageBitmap = decoded
            }
        }
    }

    LaunchedEffect(isVideoCallActive) {
        if (!isVideoCallActive) {
            remoteImageBitmap = null
        }
    }

    if (isAmbient) {
        // Low-power ambient presentation: dimmed monochrome content with no animations or video bitmaps.
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = callState.device.name.ifBlank { "Bluetooth Call" },
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = durationText,
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (isVideoCallActive) "E2EE Video" else "E2EE Active",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    val activeVideoFrame = remoteImageBitmap
    if (isVideoCallActive && activeVideoFrame != null) {
        ScreenScaffold { contentPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
            ) {
                Image(
                    bitmap = activeVideoFrame,
                    contentDescription = "Remote video feed",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )

                // Top and bottom gradient scrims keep watch controls readable over live video.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(70.dp)
                        .align(Alignment.TopCenter)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Black.copy(alpha = 0.78f), Color.Transparent)
                            )
                        )
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(84.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
                            )
                        )
                )

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(contentPadding)
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Videocam,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (callStatistics.remoteVideoFps > 0) {
                                    "$durationText • ${callStatistics.remoteVideoFps} FPS"
                                } else {
                                    durationText
                                },
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White
                            )
                        }
                        Text(
                            text = callState.device.name.ifBlank { "Bluetooth Video" },
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    WearActiveCallButtons(
                        isMuted = callState.isMuted,
                        isSpeakerOn = callState.isSpeakerOn,
                        onMuteToggle = onMuteToggle,
                        onSpeakerToggle = onSpeakerToggle,
                        onEndCall = onEndCall
                    )
                }
            }
        }
        return
    }

    ScreenScaffold { contentPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
                .padding(horizontal = 14.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (isVideoCallActive) Icons.Default.Videocam else Icons.Default.Lock,
                        contentDescription = null,
                        tint = if (isVideoCallActive) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.tertiary
                        },
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = durationText,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (isVideoCallActive) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.tertiary
                        }
                    )
                }
                Text(
                    text = callState.device.name.ifBlank { "Bluetooth Call" },
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }

            if (callMode == CallMode.PUSH_TO_TALK) {
                val pttContainer = when (pttState) {
                    PttState.LOCAL_TALKING -> MaterialTheme.colorScheme.tertiary
                    PttState.REMOTE_TALKING -> MaterialTheme.colorScheme.secondaryContainer
                    PttState.IDLE -> MaterialTheme.colorScheme.primary
                }
                val pttContent = when (pttState) {
                    PttState.LOCAL_TALKING -> MaterialTheme.colorScheme.onTertiary
                    PttState.REMOTE_TALKING -> MaterialTheme.colorScheme.onSecondaryContainer
                    PttState.IDLE -> MaterialTheme.colorScheme.onPrimary
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth(0.9f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(pttContainer)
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
                            tint = pttContent,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = when (pttState) {
                                PttState.LOCAL_TALKING -> "SPEAKING"
                                PttState.REMOTE_TALKING -> "LISTENING"
                                PttState.IDLE -> "HOLD TO TALK"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = pttContent,
                            maxLines = 1
                        )
                    }
                }
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth(0.85f)
                ) {
                    Text(
                        text = when {
                            isVideoCallActive -> "Waiting for peer video"
                            callState.isMuted -> "Muted"
                            callStatistics.remoteAudioLevel > 0.05f -> "Remote speaking"
                            else -> "Opus 16kHz • E2EE"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { callStatistics.remoteAudioLevel.coerceIn(0.04f, 1f) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            WearActiveCallButtons(
                isMuted = callState.isMuted,
                isSpeakerOn = callState.isSpeakerOn,
                onMuteToggle = onMuteToggle,
                onSpeakerToggle = onSpeakerToggle,
                onEndCall = onEndCall
            )
        }
    }
}

@Composable
private fun WearActiveCallButtons(
    isMuted: Boolean,
    isSpeakerOn: Boolean,
    onMuteToggle: () -> Unit,
    onSpeakerToggle: () -> Unit,
    onEndCall: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        FilledTonalIconButton(
            onClick = onMuteToggle,
            colors = if (isMuted) {
                IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                )
            } else {
                IconButtonDefaults.filledTonalIconButtonColors()
            }
        ) {
            Icon(
                imageVector = if (isMuted) Icons.Default.MicOff else Icons.Default.Mic,
                contentDescription = if (isMuted) "Unmute" else "Mute"
            )
        }

        FilledIconButton(
            onClick = onEndCall,
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = MaterialTheme.colorScheme.error,
                contentColor = MaterialTheme.colorScheme.onError
            )
        ) {
            Icon(
                imageVector = Icons.Default.CallEnd,
                contentDescription = "End Call"
            )
        }

        FilledTonalIconButton(
            onClick = onSpeakerToggle,
            colors = if (isSpeakerOn) {
                IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            } else {
                IconButtonDefaults.filledTonalIconButtonColors()
            }
        ) {
            Icon(
                imageVector = if (isSpeakerOn) {
                    Icons.AutoMirrored.Filled.VolumeUp
                } else {
                    Icons.AutoMirrored.Filled.VolumeDown
                },
                contentDescription = if (isSpeakerOn) "Earpiece" else "Speaker"
            )
        }
    }
}

private fun decodeWearVideoBitmap(frame: AssembledVideoFrame): Bitmap? {
    return runCatching {
        val raw = BitmapFactory.decodeByteArray(frame.imageBytes, 0, frame.imageBytes.size)
            ?: return null
        val rot = ((frame.rotationDegrees % 360) + 360) % 360
        if (rot == 0) {
            raw
        } else {
            val matrix = Matrix().apply { postRotate(rot.toFloat()) }
            Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true).also {
                if (it !== raw) raw.recycle()
            }
        }
    }.getOrNull()
}

@WearPreviewDevices
@WearPreviewFontScales
@Composable
private fun WearActiveCallPreview() {
    BlueLinkWearTheme {
        AppScaffold {
            WearActiveCallScreen(
                callState = CallState.InCall(
                    device = BluetoothDeviceModel("Pixel 9", "AA:BB:CC:DD:EE:FF", isBonded = true),
                    startTimeMs = 0L
                ),
                callStatistics = CallStatistics(
                    callDurationSeconds = 75,
                    remoteAudioLevel = 0.6f
                ),
                callMode = CallMode.FULL_DUPLEX,
                pttState = PttState.IDLE,
                onMuteToggle = {},
                onSpeakerToggle = {},
                onEndCall = {},
                onPttPress = {},
                onPttRelease = {}
            )
        }
    }
}

@WearPreviewDevices
@Composable
private fun WearIncomingVideoPreview() {
    BlueLinkWearTheme {
        AppScaffold {
            WearIncomingCallScreen(
                callState = CallState.Incoming(
                    device = BluetoothDeviceModel("Pixel 9 Pro", "AA:BB:CC:DD:EE:FF", isBonded = true),
                    isVideoCall = true
                ),
                onAccept = {},
                onReject = {}
            )
        }
    }
}
