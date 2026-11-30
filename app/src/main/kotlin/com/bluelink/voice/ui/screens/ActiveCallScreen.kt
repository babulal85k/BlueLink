package com.bluelink.voice.ui.screens

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.VolumeDown
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bluelink.voice.calling.CallMode
import com.bluelink.voice.calling.PttState
import com.bluelink.voice.common.CallState
import com.bluelink.voice.common.CallStatistics
import com.bluelink.voice.ui.components.AudioVisualizer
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
    modifier: Modifier = Modifier
) {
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

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF0F172A), // Dark slate
                        Color(0xFF020617)  // Deep black
                    )
                )
            )
            .padding(24.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Header: Call status & duration
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(top = 24.dp)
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
                        text = "E2EE ENCRYPTED CALL",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFF10B981),
                        letterSpacing = 2.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = callState.device.name.ifBlank { "Bluetooth Device" },
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )

                Text(
                    text = callState.device.address,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.5f),
                    fontSize = 12.sp
                )

                Spacer(modifier = Modifier.height(10.dp))

                // Call Duration & Mode Badge
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(Color.White.copy(alpha = 0.1f))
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
                                if (callMode == CallMode.PUSH_TO_TALK) Color(0xFFF59E0B).copy(alpha = 0.2f)
                                else Color(0xFF38BDF8).copy(alpha = 0.2f)
                            )
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = if (callMode == CallMode.PUSH_TO_TALK) "PUSH-TO-TALK" else "FULL-DUPLEX",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (callMode == CallMode.PUSH_TO_TALK) Color(0xFFFBBF24) else Color(0xFF38BDF8),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Middle: Animated Caller Avatar + Audio Visualizer
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(vertical = 12.dp)
            ) {
                // Pulsing Avatar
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

                // Remote Voice Visualizer (Incoming)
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

                // Call Quality & Codec Badge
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

            // Bottom Controls Bar
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(bottom = 16.dp)
            ) {
                // If in Push-to-Talk mode: Render Hold-To-Speak Button
                if (callMode == CallMode.PUSH_TO_TALK) {
                    val pttButtonColor = when (pttState) {
                        PttState.LOCAL_TALKING -> Color(0xFF10B981) // Green
                        PttState.REMOTE_TALKING -> Color(0xFFF59E0B) // Amber
                        PttState.IDLE -> Color(0xFF3B82F6) // Blue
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

                    Spacer(modifier = Modifier.height(16.dp))
                } else {
                    // Local Mic Visualizer Indicator for Full-Duplex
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

                    Spacer(modifier = Modifier.height(16.dp))
                }

                // Action Buttons: Mute, End Call, Speaker
                Row(
                    modifier = Modifier.fillMaxWidth(0.85f),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Mute Button
                    IconButton(
                        onClick = onMuteToggle,
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = if (callState.isMuted) Color(0xFFEF4444) else Color.White.copy(alpha = 0.15f),
                            contentColor = Color.White
                        ),
                        modifier = Modifier.size(56.dp)
                    ) {
                        Icon(
                            imageVector = if (callState.isMuted) Icons.Default.MicOff else Icons.Default.Mic,
                            contentDescription = if (callState.isMuted) "Unmute" else "Mute",
                            modifier = Modifier.size(28.dp)
                        )
                    }

                    // End Call Button
                    IconButton(
                        onClick = onEndCall,
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = Color(0xFFDC2626),
                            contentColor = Color.White
                        ),
                        modifier = Modifier.size(68.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CallEnd,
                            contentDescription = "End Call",
                            modifier = Modifier.size(36.dp)
                        )
                    }

                    // Speaker Button
                    IconButton(
                        onClick = onSpeakerToggle,
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = if (callState.isSpeakerOn) Color(0xFF38BDF8) else Color.White.copy(alpha = 0.15f),
                            contentColor = if (callState.isSpeakerOn) Color(0xFF0F172A) else Color.White
                        ),
                        modifier = Modifier.size(56.dp)
                    ) {
                        Icon(
                            imageVector = if (callState.isSpeakerOn) Icons.Default.VolumeUp else Icons.Default.VolumeDown,
                            contentDescription = if (callState.isSpeakerOn) "Earpiece" else "Speaker",
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
            }
        }
    }
}
