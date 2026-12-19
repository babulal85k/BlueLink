package com.bluelink.voice.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.BluetoothDisabled
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.GppBad
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PendingActions
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bluelink.voice.common.BluetoothConnectionState
import com.bluelink.voice.common.BluetoothDeviceModel
import com.bluelink.voice.security.ActiveSecureSessionState
import com.bluelink.voice.security.PeerVerificationStatus
import com.bluelink.voice.security.SecurityDashboardSummary
import com.bluelink.voice.security.VerifiedContactUiModel
import com.bluelink.voice.ui.components.ContactAvatar
import com.bluelink.voice.ui.components.ModernIconBadge
import com.bluelink.voice.ui.components.ModernSectionHeader
import com.bluelink.voice.ui.components.ModernSurfaceCard
import com.bluelink.voice.ui.theme.BlueLinkAmber
import com.bluelink.voice.ui.theme.BlueLinkCyan
import com.bluelink.voice.ui.theme.BlueLinkEmerald
import com.bluelink.voice.ui.theme.BlueLinkRose
import com.bluelink.voice.ui.theme.BlueLinkViolet
import com.bluelink.voice.ui.viewmodel.VoiceCallViewModel
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@Composable
fun PairingVerificationScreen(
    viewModel: VoiceCallViewModel,
    modifier: Modifier = Modifier,
    onOpenPairingFlow: () -> Unit = {}
) {
    val dashboard by viewModel.securityDashboard.collectAsStateWithLifecycle()
    val connectionState by viewModel.connectionState.collectAsStateWithLifecycle()
    val connectedDevice = (connectionState as? BluetoothConnectionState.Connected)?.device

    var selectedContactAddress by rememberSaveable { mutableStateOf<String?>(null) }
    val selectedContact = remember(selectedContactAddress, dashboard.verifiedContacts) {
        selectedContactAddress?.let { addr ->
            dashboard.verifiedContacts.firstOrNull { it.address.equals(addr, ignoreCase = true) }
        }
    }

    // If the currently viewed contact was revoked/removed externally, return to the dashboard.
    LaunchedEffect(selectedContactAddress, selectedContact) {
        if (selectedContactAddress != null && selectedContact == null) {
            selectedContactAddress = null
        }
    }

    if (selectedContact != null) {
        BackHandler { selectedContactAddress = null }
        VerifiedContactDetailsScreen(
            contact = selectedContact,
            onBack = { selectedContactAddress = null },
            onRevokeTrust = { address ->
                viewModel.revokeAuthorizedDevice(address)
                selectedContactAddress = null
            },
            modifier = modifier
        )
    } else {
        SecurityDashboardContent(
            dashboard = dashboard,
            connectedDevice = connectedDevice,
            onConfirmSas = { device -> viewModel.approveDeviceVerification(device) },
            onRejectSas = { viewModel.rejectDeviceVerification() },
            onOpenContactDetails = { contact -> selectedContactAddress = contact.address },
            onOpenPairingFlow = onOpenPairingFlow,
            modifier = modifier
        )
    }
}

@Composable
private fun SecurityDashboardContent(
    dashboard: SecurityDashboardSummary,
    connectedDevice: BluetoothDeviceModel?,
    onConfirmSas: (BluetoothDeviceModel) -> Unit,
    onRejectSas: () -> Unit,
    onOpenContactDetails: (VerifiedContactUiModel) -> Unit,
    onOpenPairingFlow: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Dashboard Overview Header + 2x2 Real Metrics Grid
        item(key = "dashboard_metrics") {
            SecurityOverviewMetricsSection(dashboard = dashboard)
        }

        // Active Secure Session Card
        item(key = "active_secure_session") {
            ModernSectionHeader(
                title = "Active Secure Session",
                subtitle = if (dashboard.activeSession.isConnected) {
                    "Live end-to-end encrypted Bluetooth RFCOMM session"
                } else {
                    "Cryptographic session status for connected peer"
                }
            )
            Spacer(Modifier.height(10.dp))
            ActiveSecureSessionCard(
                session = dashboard.activeSession,
                connectedDevice = connectedDevice,
                onConfirmSas = onConfirmSas,
                onRejectSas = onRejectSas,
                onOpenPairingFlow = onOpenPairingFlow
            )
        }

        // Verified Contacts Header
        item(key = "verified_contacts_header") {
            ModernSectionHeader(
                title = "Verified Contacts",
                count = dashboard.totalVerifiedCount,
                subtitle = "Contacts verified via ECDH P-256 and 6-digit SAS confirmation"
            )
        }

        if (dashboard.verifiedContacts.isEmpty()) {
            item(key = "verified_contacts_empty") {
                EmptyVerifiedContactsCard(onOpenPairingFlow = onOpenPairingFlow)
            }
        } else {
            items(
                items = dashboard.verifiedContacts,
                key = { it.address }
            ) { contact ->
                VerifiedContactCard(
                    contact = contact,
                    onClick = { onOpenContactDetails(contact) }
                )
            }
        }

        // Security Architecture Footer
        item(key = "security_architecture") {
            Spacer(Modifier.height(4.dp))
            SecurityArchitectureCard()
        }
    }
}

@Composable
private fun SecurityOverviewMetricsSection(
    dashboard: SecurityDashboardSummary
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ModernSectionHeader(
            title = "Identity Verification",
            subtitle = "Cryptographic trust dashboard • 100% offline"
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            DashboardMetricTile(
                icon = Icons.Default.VerifiedUser,
                accent = BlueLinkEmerald,
                label = "Total Verified",
                value = dashboard.totalVerifiedCount.toString(),
                modifier = Modifier.weight(1f)
            )
            DashboardMetricTile(
                icon = Icons.Default.BluetoothConnected,
                accent = BlueLinkCyan,
                label = "Connected Verified",
                value = dashboard.connectedVerifiedCount.toString(),
                modifier = Modifier.weight(1f)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            DashboardMetricTile(
                icon = Icons.Default.PendingActions,
                accent = if (dashboard.pendingVerificationCount > 0) BlueLinkAmber else BlueLinkViolet,
                label = "Pending Requests",
                value = dashboard.pendingVerificationCount.toString(),
                modifier = Modifier.weight(1f)
            )
            DashboardMetricTile(
                icon = Icons.Default.BluetoothDisabled,
                accent = Color(0xFF94A3B8),
                label = "Offline Verified",
                value = dashboard.disconnectedVerifiedCount.toString(),
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun DashboardMetricTile(
    icon: ImageVector,
    accent: Color,
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    ModernSurfaceCard(
        borderColor = accent.copy(alpha = 0.28f),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ModernIconBadge(
                icon = icon,
                tint = accent,
                size = 38.dp,
                iconSize = 19.dp,
                cornerRadius = 12.dp
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun ActiveSecureSessionCard(
    session: ActiveSecureSessionState,
    connectedDevice: BluetoothDeviceModel?,
    onConfirmSas: (BluetoothDeviceModel) -> Unit,
    onRejectSas: () -> Unit,
    onOpenPairingFlow: () -> Unit
) {
    if (!session.isConnected) {
        ModernSurfaceCard {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ModernIconBadge(
                        icon = Icons.Default.Shield,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        size = 42.dp,
                        iconSize = 20.dp
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "No active secure session",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Connect to a BlueLink peer to start ECDH P-256 key exchange and verify identity.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                FilledTonalButton(
                    onClick = onOpenPairingFlow,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Default.Devices,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Connect a Peer Device", fontWeight = FontWeight.SemiBold)
                }
            }
        }
        return
    }

    var nowMs by remember(session.connectedAtMs) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(session.isConnected, session.connectedAtMs) {
        while (session.isConnected && session.connectedAtMs != null) {
            nowMs = System.currentTimeMillis()
            delay(1000L)
        }
    }
    val durationText = session.connectedAtMs?.let { formatSessionDuration(nowMs - it) } ?: "--:--"

    val accent = when (session.verificationStatus) {
        PeerVerificationStatus.VERIFIED -> BlueLinkEmerald
        PeerVerificationStatus.IDENTITY_CHANGED -> BlueLinkRose
        PeerVerificationStatus.SAS_FAILED -> BlueLinkRose
        PeerVerificationStatus.PENDING_SAS -> BlueLinkAmber
        PeerVerificationStatus.HANDSHAKING -> BlueLinkCyan
        PeerVerificationStatus.DISCONNECTED -> Color(0xFF64748B)
    }

    val statusBadgeText = when (session.verificationStatus) {
        PeerVerificationStatus.VERIFIED -> "VERIFIED SESSION"
        PeerVerificationStatus.IDENTITY_CHANGED -> "IDENTITY CHANGED"
        PeerVerificationStatus.SAS_FAILED -> "SAS MISMATCH"
        PeerVerificationStatus.PENDING_SAS -> "PENDING 6-DIGIT SAS"
        PeerVerificationStatus.HANDSHAKING -> "HANDSHAKING"
        PeerVerificationStatus.DISCONNECTED -> "DISCONNECTED"
    }

    ModernSurfaceCard(borderColor = accent.copy(alpha = 0.45f)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Peer header + verification status badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ContactAvatar(
                    displayName = session.peerDisplayName ?: "Peer",
                    address = session.peerAddress ?: "",
                    isConnected = true,
                    size = 46.dp
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = session.peerDisplayName ?: "Connected Peer",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = session.connectionStatusLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = accent,
                        fontWeight = FontWeight.Medium
                    )
                    if (!session.peerDeviceModel.isNullOrBlank()) {
                        Text(
                            text = "Model: ${session.peerDeviceModel}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                StatusPill(text = statusBadgeText, color = accent)
            }

            // Session cryptographic parameters grid
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SessionDetailPill(
                    label = "Encryption",
                    value = session.encryptionAlgorithm,
                    modifier = Modifier.weight(1f)
                )
                SessionDetailPill(
                    label = "Key Exchange",
                    value = session.keyExchangeMethod,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SessionDetailPill(
                    label = "Session Status",
                    value = when (session.verificationStatus) {
                        PeerVerificationStatus.VERIFIED -> "Verified & Trusted"
                        PeerVerificationStatus.IDENTITY_CHANGED -> "Re-verification Required"
                        PeerVerificationStatus.SAS_FAILED -> "Rejected (Untrusted)"
                        PeerVerificationStatus.PENDING_SAS -> "Awaiting SAS Match"
                        PeerVerificationStatus.HANDSHAKING -> "Exchanging Keys..."
                        PeerVerificationStatus.DISCONNECTED -> "Disconnected"
                    },
                    modifier = Modifier.weight(1f)
                )
                SessionDetailPill(
                    label = "Duration",
                    value = durationText,
                    modifier = Modifier.weight(1f)
                )
            }

            // State-specific verification body
            when (session.verificationStatus) {
                PeerVerificationStatus.HANDSHAKING -> {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = BlueLinkCyan.copy(alpha = 0.10f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.5.dp,
                                color = BlueLinkCyan
                            )
                            Text(
                                text = "Exchanging ECDH P-256 keys to compute the 6-digit Short Authentication String...",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                PeerVerificationStatus.IDENTITY_CHANGED -> {
                    IdentityChangedWarningBox(
                        previousFingerprint = session.previousFingerprintHex,
                        newFingerprint = session.fingerprintHex,
                        sasCode = session.sasCode
                    )
                    if (connectedDevice != null && session.sasCode != null) {
                        SasActionButtons(
                            confirmLabel = "Confirm New 6-Digit SAS & Trust",
                            onConfirm = { onConfirmSas(connectedDevice) },
                            onReject = onRejectSas
                        )
                    }
                }

                PeerVerificationStatus.PENDING_SAS -> {
                    SasVerificationCodeBox(
                        sasCode = session.sasCode,
                        fingerprintHex = session.fingerprintHex,
                        accent = BlueLinkAmber,
                        helperText = "Compare this 6-digit SAS code with ${session.peerDisplayName ?: "the other device"} in person or over voice. Only confirm if both screens show the exact same digits."
                    )
                    if (connectedDevice != null && session.sasCode != null) {
                        SasActionButtons(
                            confirmLabel = "Confirm 6-Digit SAS & Trust",
                            onConfirm = { onConfirmSas(connectedDevice) },
                            onReject = onRejectSas
                        )
                    }
                }

                PeerVerificationStatus.SAS_FAILED -> {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = BlueLinkRose.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, BlueLinkRose.copy(alpha = 0.40f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.GppBad,
                                contentDescription = null,
                                tint = BlueLinkRose,
                                modifier = Modifier.size(22.dp)
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "Verification Failed — Peer Not Trusted",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = BlueLinkRose
                                )
                                Text(
                                    text = session.statusDetail
                                        ?: "The 6-digit SAS codes did not match. Do not trust this session unless you reconnect and verify matching codes.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }

                PeerVerificationStatus.VERIFIED -> {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = BlueLinkEmerald.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, BlueLinkEmerald.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Lock,
                                    contentDescription = null,
                                    tint = BlueLinkEmerald,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "6-Digit SAS Confirmed • Identity Matched",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = BlueLinkEmerald
                                )
                            }
                            if (!session.fingerprintHex.isNullOrBlank()) {
                                Text(
                                    text = "Fingerprint: ${session.fingerprintHex}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                PeerVerificationStatus.DISCONNECTED -> Unit
            }
        }
    }
}

@Composable
private fun IdentityChangedWarningBox(
    previousFingerprint: String?,
    newFingerprint: String?,
    sasCode: String?
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = BlueLinkRose.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, BlueLinkRose.copy(alpha = 0.50f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.WarningAmber,
                    contentDescription = null,
                    tint = BlueLinkRose,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = "SECURITY WARNING: IDENTITY CHANGED",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = BlueLinkRose
                )
            }
            Text(
                text = "This device's cryptographic identity key changed since it was last verified. This can happen if BlueLink was reinstalled, the device was reset/replaced, or an unauthorized device is using this address. BlueLink will NOT silently trust the new identity.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (!previousFingerprint.isNullOrBlank()) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "PREVIOUSLY VERIFIED FINGERPRINT",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = previousFingerprint,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (!newFingerprint.isNullOrBlank()) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "NEW PRESENTED FINGERPRINT",
                        style = MaterialTheme.typography.labelSmall,
                        color = BlueLinkRose,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = newFingerprint,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            if (!sasCode.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "NEW 6-DIGIT SAS CODE",
                            style = MaterialTheme.typography.labelSmall,
                            color = BlueLinkRose,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = sasCode,
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.ExtraBold,
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 4.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SasVerificationCodeBox(
    sasCode: String?,
    fingerprintHex: String?,
    accent: Color,
    helperText: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(vertical = 16.dp, horizontal = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "6-DIGIT SHORT AUTHENTICATION STRING (SAS)",
                    style = MaterialTheme.typography.labelSmall,
                    color = accent,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.9.sp
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = sasCode ?: "--- ---",
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 5.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (!fingerprintHex.isNullOrBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = fingerprintHex,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
        Text(
            text = helperText,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SasActionButtons(
    confirmLabel: String,
    onConfirm: () -> Unit,
    onReject: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = onConfirm,
            shape = RoundedCornerShape(14.dp),
            contentPadding = PaddingValues(vertical = 12.dp),
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(
                containerColor = BlueLinkEmerald,
                contentColor = Color(0xFF022C22)
            )
        ) {
            Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(confirmLabel, fontWeight = FontWeight.Bold)
        }
        OutlinedButton(
            onClick = onReject,
            shape = RoundedCornerShape(14.dp),
            contentPadding = PaddingValues(vertical = 11.dp),
            border = BorderStroke(1.dp, BlueLinkRose.copy(alpha = 0.55f)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = BlueLinkRose),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text("Codes Don't Match (Reject)", fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun EmptyVerifiedContactsCard(
    onOpenPairingFlow: () -> Unit
) {
    ModernSurfaceCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                    .border(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f), CircleShape)
            ) {
                Icon(
                    imageVector = Icons.Default.VerifiedUser,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(32.dp)
                )
            }
            Text(
                text = "No Verified Contacts Yet",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Text(
                text = "Bluetooth pairing alone does not verify a contact's cryptographic identity. Connect to another BlueLink device, complete the ECDH P-256 key exchange, and manually compare and confirm the 6-digit SAS code to add a verified contact.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(4.dp))
            Button(
                onClick = onOpenPairingFlow,
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Bluetooth,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text("Open Pairing & Verification", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun VerifiedContactCard(
    contact: VerifiedContactUiModel,
    onClick: () -> Unit
) {
    val verificationAccent = if (contact.hasIdentityWarning) BlueLinkRose else BlueLinkEmerald
    val onlineAccent = if (contact.isOnline) BlueLinkEmerald else Color(0xFF94A3B8)

    ModernSurfaceCard(
        onClick = onClick,
        borderColor = if (contact.hasIdentityWarning) {
            BlueLinkRose.copy(alpha = 0.45f)
        } else if (contact.isOnline) {
            BlueLinkEmerald.copy(alpha = 0.38f)
        } else {
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Top row: Avatar, Name, Online/Offline badge, Chevron
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ContactAvatar(
                    displayName = contact.displayName,
                    address = contact.address,
                    isConnected = contact.isOnline,
                    size = 44.dp
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = contact.displayName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        StatusPill(
                            text = if (contact.isOnline) "Online" else "Offline",
                            color = onlineAccent
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = buildString {
                            append("Bluetooth: ")
                            append(contact.bluetoothName)
                            if (!contact.deviceModel.isNullOrBlank()) {
                                append(" • ")
                                append(contact.deviceModel)
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "View identity details",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
            }

            // Verification status + 6-digit SAS status pills
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusPill(
                    text = contact.verificationStatusLabel,
                    color = verificationAccent,
                    icon = if (contact.hasIdentityWarning) Icons.Default.WarningAmber else Icons.Default.VerifiedUser
                )
                StatusPill(
                    text = contact.sasVerificationStatusLabel,
                    color = if (contact.hasIdentityWarning) BlueLinkAmber else BlueLinkCyan,
                    icon = Icons.Default.Key
                )
            }

            // Safe readable identity fingerprint
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Fingerprint,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = contact.fingerprintHex,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Timestamps row: Verified & Last Connected
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Verified",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 10.sp
                    )
                    Text(
                        text = formatTimestamp(contact.verifiedTimestampMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Medium
                    )
                }
                Spacer(Modifier.width(8.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.End
                ) {
                    Text(
                        text = "Last Connected",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 10.sp
                    )
                    Text(
                        text = contact.lastConnectedTimestampMs?.let { formatTimestamp(it) } ?: "Not recorded",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}

@Composable
private fun VerifiedContactDetailsScreen(
    contact: VerifiedContactUiModel,
    onBack: () -> Unit,
    onRevokeTrust: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showRevokeDialog by remember { mutableStateOf(false) }
    val statusAccent = when {
        contact.hasIdentityWarning -> BlueLinkRose
        contact.isOnline -> BlueLinkEmerald
        else -> MaterialTheme.colorScheme.primary
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Top navigation bar row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back to Security Dashboard"
                )
            }
            Spacer(Modifier.width(4.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Verified Contact Details",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Cryptographic identity & session details",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Identity Hero Card
        ModernSurfaceCard(borderColor = statusAccent.copy(alpha = 0.40f)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ContactAvatar(
                    displayName = contact.displayName,
                    address = contact.address,
                    isConnected = contact.isOnline,
                    size = 64.dp
                )
                Text(
                    text = contact.displayName,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusPill(
                        text = contact.verificationStatusLabel,
                        color = if (contact.hasIdentityWarning) BlueLinkRose else BlueLinkEmerald,
                        icon = if (contact.hasIdentityWarning) Icons.Default.WarningAmber else Icons.Default.VerifiedUser
                    )
                    StatusPill(
                        text = if (contact.isOnline) "Online" else "Offline",
                        color = if (contact.isOnline) BlueLinkEmerald else Color(0xFF94A3B8)
                    )
                }
            }
        }

        if (contact.hasIdentityWarning) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = BlueLinkRose.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, BlueLinkRose.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Default.ErrorOutline,
                        contentDescription = null,
                        tint = BlueLinkRose,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "The currently connected peer presented a different cryptographic identity key than the one saved below. Return to the Active Secure Session card to compare the new 6-digit SAS code or revoke trust.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        // Verified Identity Fingerprint Card
        ModernSurfaceCard {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Fingerprint,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Verified Identity Fingerprint",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(
                        onClick = {
                            val clipboard = context.getSystemService(ClipboardManager::class.java)
                            clipboard?.setPrimaryClip(
                                ClipData.newPlainText(
                                    "BlueLink Verified Fingerprint",
                                    contact.fingerprintHex
                                )
                            )
                            Toast.makeText(context, "Public fingerprint copied", Toast.LENGTH_SHORT).show()
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = "Copy fingerprint",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = contact.fingerprintHex,
                        style = MaterialTheme.typography.bodyMedium,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp, horizontal = 10.dp)
                    )
                }
                Text(
                    text = "Safe public SHA-256 identity digest. Private keys and AES-256-GCM session keys are never stored or displayed.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Device & Verification Metadata Card
        ModernSurfaceCard {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                DetailInfoRow(
                    icon = Icons.Default.Bluetooth,
                    label = "Bluetooth Device Name",
                    value = contact.bluetoothName
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                DetailInfoRow(
                    icon = Icons.Default.PhoneAndroid,
                    label = "Device Model",
                    value = contact.deviceModel ?: "Unavailable (received on encrypted connect)"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                DetailInfoRow(
                    icon = Icons.Default.Key,
                    label = "Verification Method",
                    value = contact.verificationMethod
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                DetailInfoRow(
                    icon = Icons.Default.VerifiedUser,
                    label = "6-Digit SAS Status",
                    value = contact.sasVerificationStatusLabel
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                DetailInfoRow(
                    icon = Icons.Default.Schedule,
                    label = "Verified Timestamp",
                    value = formatTimestamp(contact.verifiedTimestampMs)
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                DetailInfoRow(
                    icon = Icons.Default.BluetoothConnected,
                    label = "Last Successful Connection",
                    value = contact.lastConnectedTimestampMs?.let { formatTimestamp(it) } ?: "Not recorded"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                DetailInfoRow(
                    icon = Icons.Default.Lock,
                    label = "Encryption Status",
                    value = contact.encryptionStatusLabel
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                DetailInfoRow(
                    icon = Icons.Default.Shield,
                    label = "Current Session Status",
                    value = contact.currentSessionStatusLabel
                )
            }
        }

        // Revoke Trust Action
        Button(
            onClick = { showRevokeDialog = true },
            shape = RoundedCornerShape(14.dp),
            contentPadding = PaddingValues(vertical = 13.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = BlueLinkRose,
                contentColor = Color.White
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                imageVector = Icons.Default.DeleteForever,
                contentDescription = null,
                modifier = Modifier.size(19.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text("Revoke Trust / Remove Verified Device", fontWeight = FontWeight.Bold)
        }
    }

    if (showRevokeDialog) {
        AlertDialog(
            onDismissRequest = { showRevokeDialog = false },
            icon = {
                Icon(
                    imageVector = Icons.Default.WarningAmber,
                    contentDescription = null,
                    tint = BlueLinkRose
                )
            },
            title = {
                Text("Revoke Trust for ${contact.displayName}?")
            },
            text = {
                Text(
                    "This removes the saved verified identity fingerprint and invalidates trust immediately. You will need to connect and manually confirm the 6-digit SAS code again before trusting this device."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showRevokeDialog = false
                        onRevokeTrust(contact.address)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BlueLinkRose,
                        contentColor = Color.White
                    )
                ) {
                    Text("Revoke Trust", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRevokeDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun DetailInfoRow(
    icon: ImageVector,
    label: String,
    value: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(18.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun StatusPill(
    text: String,
    color: Color,
    icon: ImageVector? = null
) {
    Surface(
        shape = CircleShape,
        color = color.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = color,
                    modifier = Modifier.size(13.dp)
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = color,
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SessionDetailPill(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 10.sp
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SecurityArchitectureCard() {
    ModernSurfaceCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "SECURITY ARCHITECTURE",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SecuritySpecChip("Key Exchange", "ECDH P-256", Modifier.weight(1f))
                SecuritySpecChip("Cipher", "AES-256-GCM", Modifier.weight(1f))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SecuritySpecChip("Anti-Replay", "64-Packet Window", Modifier.weight(1f))
                SecuritySpecChip("Cloud Servers", "Zero (100% Offline)", Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun SecuritySpecChip(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

private fun formatTimestamp(timestampMs: Long): String {
    if (timestampMs <= 0L) return "Not recorded"
    return DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Locale.getDefault())
        .format(Date(timestampMs))
}

private fun formatSessionDuration(durationMs: Long): String {
    val totalSeconds = (durationMs / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%dh %02dm %02ds", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}
