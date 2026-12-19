package com.bluelink.voice.ui.screens

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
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
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.pm.PackageInfoCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bluelink.voice.core.ui.R
import com.bluelink.voice.calling.CallMode
import com.bluelink.voice.ui.components.ContactAvatar
import com.bluelink.voice.ui.components.ModernIconBadge
import com.bluelink.voice.ui.components.ModernSectionHeader
import com.bluelink.voice.ui.components.ModernSurfaceCard
import com.bluelink.voice.ui.theme.BlueLinkCyan
import com.bluelink.voice.ui.theme.BlueLinkEmerald
import com.bluelink.voice.ui.theme.BlueLinkViolet
import com.bluelink.voice.ui.viewmodel.VoiceCallViewModel

@Composable
fun SettingsScreen(
    viewModel: VoiceCallViewModel,
    modifier: Modifier = Modifier
) {
    val callMode by viewModel.callMode.collectAsStateWithLifecycle()
    val authorizedDevices by viewModel.authorizedDevices.collectAsStateWithLifecycle()
    val autoConnectSettings by viewModel.autoConnectSettings.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var selectedBitrate by remember { mutableStateOf("20 kbps") }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Section: Communication Mode
        item {
            ModernSectionHeader(
                title = "Communication Mode",
                subtitle = "Choose simultaneous voice or walkie-talkie push-to-talk"
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ModeSelectCard(
                    icon = Icons.Default.Mic,
                    title = "Full-Duplex",
                    subtitle = "Two-way phone call",
                    selected = callMode == CallMode.FULL_DUPLEX,
                    accent = BlueLinkCyan,
                    onClick = { viewModel.setCallMode(CallMode.FULL_DUPLEX) },
                    modifier = Modifier.weight(1f)
                )
                ModeSelectCard(
                    icon = Icons.Default.Radio,
                    title = "Push-To-Talk",
                    subtitle = "Hold-to-speak PTT",
                    selected = callMode == CallMode.PUSH_TO_TALK,
                    accent = BlueLinkEmerald,
                    onClick = { viewModel.setCallMode(CallMode.PUSH_TO_TALK) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Section: Connection & Reliability
        item {
            ModernSectionHeader(
                title = "Connection & Reliability",
                subtitle = "Control automatic Bluetooth pairing and link recovery"
            )
            Spacer(modifier = Modifier.height(10.dp))
            ModernSurfaceCard {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ModernIconBadge(
                            icon = Icons.Default.BluetoothConnected,
                            tint = BlueLinkEmerald,
                            size = 40.dp,
                            iconSize = 20.dp
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                            Text(
                                text = "Auto-Connect Paired Devices",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            val subtitle = if (!autoConnectSettings.isAutoConnectEnabled &&
                                autoConnectSettings.enabledAddresses.isNotEmpty()
                            ) {
                                "Enabled individually for ${autoConnectSettings.enabledAddresses.size} device(s)."
                            } else {
                                "Automatically connect when paired peers are nearby."
                            }
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = autoConnectSettings.isAutoConnectEnabled,
                            onCheckedChange = { viewModel.setAutoConnectEnabled(it) }
                        )
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ModernIconBadge(
                            icon = Icons.Default.Refresh,
                            tint = BlueLinkCyan,
                            size = 40.dp,
                            iconSize = 20.dp
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                            Text(
                                text = "Auto-Reconnect Dropped Link",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Re-establishes RFCOMM socket if connection drops.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = autoConnectSettings.isAutoReconnectEnabled,
                            onCheckedChange = { viewModel.setAutoReconnectEnabled(it) }
                        )
                    }
                }
            }
        }

        // Section: Opus Audio Quality
        item {
            ModernSectionHeader(
                title = "Voice Engine & Codec",
                subtitle = "16 kHz Concentus Opus VoIP (20ms frames)"
            )
            Spacer(modifier = Modifier.height(10.dp))
            ModernSurfaceCard {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ModernIconBadge(
                            icon = Icons.Default.GraphicEq,
                            tint = BlueLinkViolet,
                            size = 38.dp,
                            iconSize = 19.dp
                        )
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Opus Bitrate",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Higher bitrate improves vocal clarity over Bluetooth.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("12 kbps", "16 kbps", "20 kbps", "24 kbps").forEach { rate ->
                            val isSelected = selectedBitrate == rate
                            Surface(
                                onClick = { selectedBitrate = rate },
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = rate,
                                    textAlign = TextAlign.Center,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.onPrimary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.padding(vertical = 10.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Section: Authorized Identities
        item {
            ModernSectionHeader(
                title = "Trusted Identities",
                count = authorizedDevices.size,
                subtitle = "Cryptographically verified peers"
            )
        }

        if (authorizedDevices.isEmpty()) {
            item {
                ModernSurfaceCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ModernIconBadge(
                            icon = Icons.Default.Security,
                            tint = MaterialTheme.colorScheme.primary,
                            size = 40.dp,
                            iconSize = 20.dp
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "No verified peers yet. Devices appear here after 6-digit SAS verification.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(authorizedDevices, key = { it.address }) { dev ->
                ModernSurfaceCard(cornerRadius = 16.dp) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ContactAvatar(
                                displayName = dev.name.ifBlank { dev.address },
                                address = dev.address,
                                isConnected = false,
                                size = 40.dp
                            )
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = dev.name.ifBlank { dev.address },
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Icon(
                                        imageVector = Icons.Default.Lock,
                                        contentDescription = null,
                                        tint = BlueLinkEmerald,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                                Text(
                                    text = dev.address,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        IconButton(onClick = { viewModel.revokeAuthorizedDevice(dev.address) }) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "Revoke authorization",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        }

        // Section: Help & Tutorial
        item {
            ModernSectionHeader(
                title = "Help & Walkthrough"
            )
            Spacer(modifier = Modifier.height(10.dp))
            ModernSurfaceCard(
                onClick = { viewModel.replayOnboarding() },
                borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ModernIconBadge(
                            icon = Icons.AutoMirrored.Filled.HelpOutline,
                            tint = MaterialTheme.colorScheme.primary,
                            size = 42.dp,
                            iconSize = 21.dp
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "How BlueLink Works",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Replay the step-by-step first-time tutorial",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = "Replay",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }

        // Section: About & Developer
        item {
            ModernSectionHeader(title = "About BlueLink")
            Spacer(modifier = Modifier.height(10.dp))
            ModernSurfaceCard {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF0B1220))
                            .border(2.dp, BlueLinkCyan.copy(alpha = 0.7f), CircleShape)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_bluelink_logo),
                            contentDescription = "BlueLink Logo",
                            modifier = Modifier.size(46.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Text(
                        text = "BlueLink",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )

                    val appVersionText = remember(context) {
                        runCatching {
                            val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                context.packageManager.getPackageInfo(
                                    context.packageName,
                                    PackageManager.PackageInfoFlags.of(0)
                                )
                            } else {
                                @Suppress("DEPRECATION")
                                context.packageManager.getPackageInfo(context.packageName, 0)
                            }
                            val code = PackageInfoCompat.getLongVersionCode(pkgInfo)
                            "Version ${pkgInfo.versionName ?: "3.0"} (Build $code)"
                        }.getOrDefault("Version 3.0")
                    }
                    Spacer(Modifier.height(4.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                        shape = CircleShape
                    ) {
                        Text(
                            text = appVersionText,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Text(
                        text = "100% offline peer-to-peer voice calling, live video, encrypted chat, and friend finding over direct Bluetooth—no internet or servers.",
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.height(16.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                    Spacer(modifier = Modifier.height(16.dp))

                    // Developer Card
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Person,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(24.dp)
                            )
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "Babu Lal Mandal",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Icon(
                                    imageVector = Icons.Default.Verified,
                                    contentDescription = "Verified Developer",
                                    tint = BlueLinkCyan,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Text(
                                text = "Creator & Lead Android Developer",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Medium
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Email,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(12.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "madhukarbabulal5@gmail.com",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Privacy Policy Pill
                    val proUiHost = com.bluelink.voice.ui.LocalProUiHost.current
                    Surface(
                        color = BlueLinkEmerald.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                val intent = Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse(proUiHost.privacyPolicyUrl)
                                )
                                runCatching { context.startActivity(intent) }
                            }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Security,
                                contentDescription = null,
                                tint = BlueLinkEmerald,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = proUiHost.privacyPolicyBadgeText,
                                style = MaterialTheme.typography.labelMedium,
                                color = BlueLinkEmerald,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        text = "© 2026 Babu Lal Mandal. All rights reserved.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                    )
                }
            }
        }

        // Section: System & Diagnostics
        item {
            ModernSectionHeader(title = "System & Diagnostics")
            Spacer(modifier = Modifier.height(10.dp))
            ModernSurfaceCard {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DiagRow("Android OS", "API ${Build.VERSION.SDK_INT} (${Build.VERSION.RELEASE})")
                    DiagRow("Transport", "Bluetooth Classic RFCOMM + BLE")
                    DiagRow("Encryption", "ECDH P-256 + AES-256-GCM")
                    DiagRow("Audio Codec", "Concentus Opus 16 kHz (20ms)")
                    DiagRow("Echo Canceler", "Hardware AEC Supported")
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun ModeSelectCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = if (selected) accent.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) accent else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
        ),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            ModernIconBadge(
                icon = icon,
                tint = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                size = 38.dp,
                iconSize = 19.dp
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = if (selected) accent else MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 11.sp
            )
        }
    }
}

@Composable
private fun DiagRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
