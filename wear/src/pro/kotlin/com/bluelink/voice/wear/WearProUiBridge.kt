package com.bluelink.voice.wear

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnScope
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TitleCard
import androidx.wear.compose.material3.lazy.TransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.bluelink.voice.common.BluetoothConnectionState
import com.bluelink.voice.pro.wear.WearProSyncPayload
import com.bluelink.voice.pro.wear.WearTrustedShortcut
import com.bluelink.voice.security.AuthorizedDevice

fun TransformingLazyColumnScope.wearProQuickSection(
    transformationSpec: TransformationSpec,
    connectionState: BluetoothConnectionState,
    isVerified: Boolean,
    verifiedDevices: List<AuthorizedDevice>,
    syncedPayload: WearProSyncPayload?,
    onQuickCallConnected: () -> Unit,
    onQuickPingConnected: () -> Unit,
    onConnectShortcut: (address: String, name: String) -> Unit
) {
    // Quick Communication Controls when connected
    val connected = (connectionState as? BluetoothConnectionState.Connected)?.device
    if (connected != null) {
        item {
            Button(
                onClick = onQuickCallConnected,
                icon = {
                    Icon(
                        imageVector = Icons.Default.Call,
                        contentDescription = null,
                        modifier = Modifier.size(ButtonDefaults.IconSize)
                    )
                },
                label = {
                    Text(
                        text = "Quick Call ${connected.name.ifBlank { "Peer" }}",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                secondaryLabel = {
                    Text(
                        text = if (isVerified) "Pro • Verified E2EE" else "Pro • Unverified",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .transformedHeight(this, transformationSpec)
                    .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                transformation = SurfaceTransformation(transformationSpec)
            )
        }

        if (isVerified) {
            item {
                FilledTonalButton(
                    onClick = onQuickPingConnected,
                    icon = {
                        Icon(
                            imageVector = Icons.Default.NotificationsActive,
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize)
                        )
                    },
                    label = {
                        Text(
                            text = "Quick Find Ping",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                        .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                    transformation = SurfaceTransformation(transformationSpec)
                )
            }
        }
    }

    // Phone Pro Sync Status Card
    if (syncedPayload != null) {
        item {
            TitleCard(
                title = {
                    Text(
                        text = syncedPayload.activeGroupName ?: "Pro Phone Synced",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                subtitle = {
                    Text(
                        text = "${syncedPayload.notificationProfile.displayName} • ${syncedPayload.verifiedContactCount} verified",
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                time = {
                    Icon(
                        imageVector = Icons.Default.Sync,
                        contentDescription = null,
                        modifier = Modifier.size(ButtonDefaults.IconSize),
                        tint = MaterialTheme.colorScheme.tertiary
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

    // Trusted Contact Shortcuts (synced from Phone Pro or local verified devices)
    val shortcuts: List<WearTrustedShortcut> = syncedPayload?.pinnedShortcuts?.takeIf { it.isNotEmpty() }
        ?: verifiedDevices.take(4).map {
            WearTrustedShortcut(
                address = it.address,
                displayName = it.name,
                isVerified = it.isVerified && it.sasVerified
            )
        }

    if (shortcuts.isNotEmpty()) {
        item {
            ListHeader(
                modifier = Modifier
                    .fillMaxWidth()
                    .transformedHeight(this, transformationSpec),
                transformation = SurfaceTransformation(transformationSpec)
            ) {
                Text("Trusted Shortcuts", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        items(shortcuts, key = { "pro_sc_${it.address}" }) { sc ->
            FilledTonalButton(
                onClick = { onConnectShortcut(sc.address, sc.displayName) },
                icon = {
                    Icon(
                        imageVector = Icons.Default.VerifiedUser,
                        contentDescription = null,
                        modifier = Modifier.size(ButtonDefaults.IconSize),
                        tint = MaterialTheme.colorScheme.tertiary
                    )
                },
                label = {
                    Text(
                        text = sc.displayName,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                secondaryLabel = {
                    Text(
                        text = sc.groupTag.ifBlank { if (sc.isVerified) "Verified • Tap to Link" else "Tap to Link" },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .transformedHeight(this, transformationSpec)
                    .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                transformation = SurfaceTransformation(transformationSpec)
            )
        }
    }
}
