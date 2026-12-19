package com.bluelink.voice.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bluelink.voice.chat.ChatContactSummary
import com.bluelink.voice.chat.ChatMediaType
import com.bluelink.voice.chat.ChatTransferState
import com.bluelink.voice.chat.computeContactInitials
import com.bluelink.voice.ui.theme.BlueLinkAmber
import com.bluelink.voice.ui.theme.BlueLinkCyan
import com.bluelink.voice.ui.theme.BlueLinkEmerald
import kotlin.math.abs

private val AvatarGradients = listOf(
    listOf(Color(0xFF00A884), Color(0xFF059669)),
    listOf(Color(0xFF0EA5E9), Color(0xFF0284C7)),
    listOf(Color(0xFF8B5CF6), Color(0xFF6D28D9)),
    listOf(Color(0xFFF59E0B), Color(0xFFD97706)),
    listOf(Color(0xFF14B8A6), Color(0xFF0F766E)),
    listOf(Color(0xFFEC4899), Color(0xFFBE185D)),
    listOf(Color(0xFF3B82F6), Color(0xFF1D4ED8)),
    listOf(Color(0xFF10B981), Color(0xFF047857))
)

private val WhatsAppGreen = Color(0xFF25D366)
private val WhatsAppBlueTick = Color(0xFF53BDEB)

@Composable
fun ContactAvatar(
    displayName: String,
    address: String,
    isConnected: Boolean,
    modifier: Modifier = Modifier,
    isConnecting: Boolean = false,
    size: Dp = 50.dp,
    borderColor: Color = MaterialTheme.colorScheme.surfaceContainerLow
) {
    val gradientColors = AvatarGradients[abs(address.hashCode()) % AvatarGradients.size]
    val initials = computeContactInitials(displayName)

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(Brush.linearGradient(gradientColors)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = initials,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = (size.value * 0.36f).sp
            )
        }

        if (isConnected || isConnecting) {
            val dotColor = if (isConnected) WhatsAppGreen else BlueLinkAmber
            val dotSize = (size.value * 0.28f).coerceIn(11f, 16f).dp
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(dotSize)
                    .clip(CircleShape)
                    .background(dotColor)
                    .border(2.dp, borderColor, CircleShape)
            )
        }
    }
}

@Composable
fun ChatContactRow(
    contact: ChatContactSummary,
    onOpenChat: () -> Unit,
    modifier: Modifier = Modifier,
    onVoiceCallClick: (() -> Unit)? = null,
    onVideoCallClick: (() -> Unit)? = null,
    onAutoConnectToggle: ((Boolean) -> Unit)? = null
) {
    val hasUnread = contact.unreadCount > 0
    val timestampColor = when {
        hasUnread -> WhatsAppGreen
        contact.isConnected -> BlueLinkEmerald
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val cardBg = if (contact.isConnected) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    val borderColor = if (contact.isConnected) {
        BlueLinkEmerald.copy(alpha = 0.45f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    }

    Card(
        onClick = onOpenChat,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = cardBg),
        border = BorderStroke(1.dp, borderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ContactAvatar(
                    displayName = contact.displayName,
                    address = contact.device.address,
                    isConnected = contact.isConnected,
                    isConnecting = contact.isConnecting,
                    size = 52.dp,
                    borderColor = cardBg
                )

                Spacer(Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = contact.displayName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = if (hasUnread) FontWeight.Bold else FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (contact.isVerified) {
                                Spacer(Modifier.width(5.dp))
                                Icon(
                                    imageVector = Icons.Default.VerifiedUser,
                                    contentDescription = "Verified contact",
                                    tint = BlueLinkEmerald,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }

                        Spacer(Modifier.width(8.dp))

                        Text(
                            text = contact.formattedTimestamp(),
                            style = MaterialTheme.typography.labelSmall,
                            color = timestampColor,
                            fontWeight = if (hasUnread || contact.isConnected) FontWeight.Bold else FontWeight.Medium
                        )
                    }

                    Spacer(Modifier.height(3.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val lastMsg = contact.lastMessage
                            if (lastMsg != null && lastMsg.isOutgoing) {
                                val (tickIcon, tickTint) = when (lastMsg.transferState) {
                                    ChatTransferState.DELIVERED -> Icons.Default.DoneAll to WhatsAppBlueTick
                                    ChatTransferState.FAILED -> Icons.Default.ErrorOutline to MaterialTheme.colorScheme.error
                                    else -> Icons.Default.Check to MaterialTheme.colorScheme.onSurfaceVariant
                                }
                                Icon(
                                    imageVector = tickIcon,
                                    contentDescription = null,
                                    tint = tickTint,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                            }

                            val mediaType = lastMsg?.media?.mediaType
                            if (mediaType == ChatMediaType.IMAGE || mediaType == ChatMediaType.VIDEO) {
                                Icon(
                                    imageVector = if (mediaType == ChatMediaType.VIDEO) {
                                        Icons.Default.Videocam
                                    } else {
                                        Icons.Default.PhotoCamera
                                    },
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                            }

                            Text(
                                text = contact.lastMessagePreview,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (hasUnread) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                fontWeight = if (hasUnread) FontWeight.Medium else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (hasUnread) {
                            Spacer(Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(WhatsAppGreen)
                                    .padding(horizontal = 7.dp, vertical = 2.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (contact.unreadCount > 99) "99+" else "${contact.unreadCount}",
                                    color = Color(0xFF020617),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }

                    if (onAutoConnectToggle != null || onVoiceCallClick != null || onVideoCallClick != null) {
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            if (onAutoConnectToggle != null) {
                                Surface(
                                    onClick = { onAutoConnectToggle(!contact.isAutoConnectEnabled) },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (contact.isAutoConnectEnabled) {
                                        BlueLinkEmerald.copy(alpha = 0.14f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    },
                                    border = BorderStroke(
                                        1.dp,
                                        if (contact.isAutoConnectEnabled) {
                                            BlueLinkEmerald.copy(alpha = 0.35f)
                                        } else {
                                            Color.Transparent
                                        }
                                    )
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.BluetoothConnected,
                                            contentDescription = null,
                                            tint = if (contact.isAutoConnectEnabled) {
                                                BlueLinkEmerald
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Spacer(Modifier.width(5.dp))
                                        Text(
                                            text = if (contact.isAutoConnectEnabled) "Auto-connect" else "Auto-connect off",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (contact.isAutoConnectEnabled) {
                                                BlueLinkEmerald
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 10.sp
                                        )
                                    }
                                }
                            } else {
                                Spacer(Modifier.width(1.dp))
                            }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (onVideoCallClick != null) {
                                    IconButton(
                                        onClick = onVideoCallClick,
                                        colors = IconButtonDefaults.iconButtonColors(
                                            containerColor = BlueLinkCyan.copy(alpha = 0.14f),
                                            contentColor = BlueLinkCyan
                                        ),
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Videocam,
                                            contentDescription = "Video Call ${contact.displayName}",
                                            modifier = Modifier.size(17.dp)
                                        )
                                    }
                                }
                                if (onVoiceCallClick != null) {
                                    IconButton(
                                        onClick = onVoiceCallClick,
                                        colors = IconButtonDefaults.iconButtonColors(
                                            containerColor = BlueLinkEmerald.copy(alpha = 0.16f),
                                            contentColor = BlueLinkEmerald
                                        ),
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Call,
                                            contentDescription = "Voice Call ${contact.displayName}",
                                            modifier = Modifier.size(17.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
