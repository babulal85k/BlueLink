package com.bluelink.voice.wear.screens

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalScrollCaptureInProgress
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ListHeaderDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.ScrollIndicator
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TitleCard
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.bluelink.voice.common.BluetoothConnectionState
import com.bluelink.voice.security.PeerVerificationStatus
import com.bluelink.voice.ui.viewmodel.VoiceCallViewModel

@Composable
fun WearSecurityScreen(
    viewModel: VoiceCallViewModel
) {
    val connectionState by viewModel.connectionState.collectAsStateWithLifecycle()
    val dashboard by viewModel.securityDashboard.collectAsStateWithLifecycle()
    val session = dashboard.activeSession

    val connectedDevice = (connectionState as? BluetoothConnectionState.Connected)?.device
    val listState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()
    var showConfirmDialog by remember { mutableStateOf(false) }

    ScreenScaffold(
        scrollState = listState,
        scrollIndicator = {
            if (!LocalScrollCaptureInProgress.current) {
                ScrollIndicator(state = listState)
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
                        text = when (session.verificationStatus) {
                            PeerVerificationStatus.VERIFIED -> "Verified Session"
                            PeerVerificationStatus.IDENTITY_CHANGED -> "Identity Warning"
                            else -> "Security (${dashboard.totalVerifiedCount})"
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (connectedDevice == null) {
                item {
                    TitleCard(
                        title = {
                            Text(
                                text = "No Active Session",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        subtitle = {
                            Text(
                                text = if (dashboard.totalVerifiedCount == 0) {
                                    "No verified contacts yet. Connect to compare 6-digit SAS."
                                } else {
                                    "${dashboard.totalVerifiedCount} verified contact(s) saved offline."
                                },
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        time = {
                            Icon(
                                imageVector = Icons.Default.Shield,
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
                item {
                    TitleCard(
                        title = {
                            Text(
                                text = session.peerDisplayName ?: connectedDevice.name.ifBlank { "Bluetooth Device" },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        subtitle = {
                            Text(
                                text = session.connectionStatusLabel,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        time = {
                            val icon = when (session.verificationStatus) {
                                PeerVerificationStatus.VERIFIED -> Icons.Default.CheckCircle
                                PeerVerificationStatus.IDENTITY_CHANGED,
                                PeerVerificationStatus.SAS_FAILED -> Icons.Default.WarningAmber
                                else -> Icons.Default.Lock
                            }
                            val tint = when (session.verificationStatus) {
                                PeerVerificationStatus.VERIFIED -> MaterialTheme.colorScheme.tertiary
                                PeerVerificationStatus.IDENTITY_CHANGED,
                                PeerVerificationStatus.SAS_FAILED -> MaterialTheme.colorScheme.error
                                else -> MaterialTheme.colorScheme.primary
                            }
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                modifier = Modifier.size(ButtonDefaults.IconSize),
                                tint = tint
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec)
                            .minimumVerticalContentPadding(CardDefaults.minimumVerticalListContentPadding),
                        transformation = SurfaceTransformation(transformationSpec)
                    )
                }

                if (session.verificationStatus == PeerVerificationStatus.IDENTITY_CHANGED) {
                    item {
                        TitleCard(
                            title = {
                                Text(
                                    text = "Identity Changed!",
                                    color = MaterialTheme.colorScheme.error,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            subtitle = {
                                Text(
                                    text = "Peer key changed. Compare 6-digit SAS before trusting.",
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, transformationSpec)
                                .minimumVerticalContentPadding(CardDefaults.minimumVerticalListContentPadding),
                            transformation = SurfaceTransformation(transformationSpec)
                        )
                    }
                }

                item {
                    TitleCard(
                        title = {
                            Text(
                                text = "6-Digit SAS Code",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        },
                        subtitle = {
                            Text(
                                text = session.sasCode ?: "--- ---",
                                style = MaterialTheme.typography.titleLarge,
                                fontFamily = FontFamily.Monospace
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec)
                            .minimumVerticalContentPadding(CardDefaults.minimumVerticalListContentPadding),
                        transformation = SurfaceTransformation(transformationSpec)
                    ) {
                        Text(
                            text = session.fingerprintHex ?: "Negotiating ECDH P-256...",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }

                val canConfirm = session.sasCode != null &&
                    (session.verificationStatus == PeerVerificationStatus.PENDING_SAS ||
                        session.verificationStatus == PeerVerificationStatus.IDENTITY_CHANGED)

                if (canConfirm) {
                    item {
                        Button(
                            onClick = { showConfirmDialog = true },
                            icon = {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    modifier = Modifier.size(ButtonDefaults.IconSize)
                                )
                            },
                            label = {
                                Text(
                                    text = "Confirm SAS & Trust",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.tertiary,
                                contentColor = MaterialTheme.colorScheme.onTertiary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, transformationSpec)
                                .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                            transformation = SurfaceTransformation(transformationSpec)
                        )
                    }

                    item {
                        Button(
                            onClick = { viewModel.rejectDeviceVerification() },
                            icon = {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = null,
                                    modifier = Modifier.size(ButtonDefaults.IconSize)
                                )
                            },
                            label = {
                                Text(
                                    text = "Codes Don't Match",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer
                            ),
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
    }

    AlertDialog(
        visible = showConfirmDialog && connectedDevice != null,
        onDismissRequest = { showConfirmDialog = false },
        title = { Text("Trust Device?") },
        text = {
            Text(
                text = "Confirm 6-digit SAS code ${session.sasCode ?: ""} matches the other device."
            )
        },
        confirmButton = {
            AlertDialogDefaults.ConfirmButton(
                onClick = {
                    connectedDevice?.let { viewModel.approveDeviceVerification(it) }
                    showConfirmDialog = false
                }
            )
        },
        dismissButton = {
            AlertDialogDefaults.DismissButton(
                onClick = { showConfirmDialog = false }
            )
        }
    )
}
