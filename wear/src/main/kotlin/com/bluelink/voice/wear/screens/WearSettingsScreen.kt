package com.bluelink.voice.wear.screens

import android.os.Build
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Shield
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalScrollCaptureInProgress
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ListHeaderDefaults
import androidx.wear.compose.material3.ListSubHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.ScrollIndicator
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.SwitchButton
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TitleCard
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import androidx.wear.compose.ui.tooling.preview.WearPreviewDevices
import androidx.wear.compose.ui.tooling.preview.WearPreviewFontScales
import com.bluelink.voice.calling.CallMode
import com.bluelink.voice.security.AuthorizedDevice
import com.bluelink.voice.ui.viewmodel.VoiceCallViewModel
import com.bluelink.voice.wear.theme.BlueLinkWearTheme

@Composable
fun WearSettingsScreen(
    viewModel: VoiceCallViewModel
) {
    val callMode by viewModel.callMode.collectAsStateWithLifecycle()
    val authorizedDevices by viewModel.authorizedDevices.collectAsStateWithLifecycle()

    WearSettingsContent(
        callMode = callMode,
        authorizedDevices = authorizedDevices,
        onTogglePtt = { pttEnabled ->
            viewModel.setCallMode(if (pttEnabled) CallMode.PUSH_TO_TALK else CallMode.FULL_DUPLEX)
        },
        onRevokeDevice = { address ->
            viewModel.revokeAuthorizedDevice(address)
        }
    )
}

@Composable
fun WearSettingsContent(
    callMode: CallMode,
    authorizedDevices: List<AuthorizedDevice>,
    onTogglePtt: (Boolean) -> Unit,
    onRevokeDevice: (String) -> Unit
) {
    val listState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()
    var deviceToRevoke by remember { mutableStateOf<AuthorizedDevice?>(null) }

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
                        text = "Settings",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            item {
                val isPtt = callMode == CallMode.PUSH_TO_TALK
                SwitchButton(
                    checked = isPtt,
                    onCheckedChange = onTogglePtt,
                    icon = {
                        Icon(
                            imageVector = if (isPtt) Icons.Default.Radio else Icons.Default.Mic,
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize)
                        )
                    },
                    label = {
                        Text(
                            text = "Push-to-Talk",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    secondaryLabel = {
                        Text(
                            text = if (isPtt) "Walkie-talkie mode" else "Full-Duplex voice",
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

            item {
                ListSubHeader(
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                        .minimumVerticalContentPadding(
                            ListHeaderDefaults.minimumTopListContentPadding,
                            ListHeaderDefaults.minimumBottomListContentPadding
                        ),
                    transformation = SurfaceTransformation(transformationSpec),
                    icon = {
                        Icon(
                            imageVector = Icons.Default.Shield,
                            contentDescription = null
                        )
                    },
                    label = { Text("Trusted (${authorizedDevices.size})") }
                )
            }

            if (authorizedDevices.isEmpty()) {
                item {
                    TitleCard(
                        title = { Text("No trusted peers") },
                        subtitle = { Text("Verify SAS fingerprint during a session") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec)
                            .minimumVerticalContentPadding(CardDefaults.minimumVerticalListContentPadding),
                        transformation = SurfaceTransformation(transformationSpec)
                    )
                }
            } else {
                items(authorizedDevices, key = { it.address }) { dev ->
                    Button(
                        onClick = { deviceToRevoke = dev },
                        icon = {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "Revoke",
                                modifier = Modifier.size(ButtonDefaults.IconSize),
                                tint = MaterialTheme.colorScheme.error
                            )
                        },
                        label = {
                            Text(
                                text = dev.name.ifBlank { dev.address },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        secondaryLabel = {
                            Text(
                                text = "Tap to revoke",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        colors = ButtonDefaults.filledTonalButtonColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec)
                            .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                        transformation = SurfaceTransformation(transformationSpec)
                    )
                }
            }

            item {
                ListSubHeader(
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                        .minimumVerticalContentPadding(
                            ListHeaderDefaults.minimumTopListContentPadding,
                            ListHeaderDefaults.minimumBottomListContentPadding
                        ),
                    transformation = SurfaceTransformation(transformationSpec),
                    icon = {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = null
                        )
                    },
                    label = { Text("About") }
                )
            }

            item {
                TitleCard(
                    title = { Text("BlueLink Wear") },
                    subtitle = { Text("v2.0-wear • Babu Lal Mandal") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                        .minimumVerticalContentPadding(CardDefaults.minimumVerticalListContentPadding),
                    transformation = SurfaceTransformation(transformationSpec)
                ) {
                    Text(
                        text = "RFCOMM • Opus 16kHz • E2EE\nAPI ${Build.VERSION.SDK_INT}\nmadhukarbabulal5@gmail.com\nPrivacy: github.com/babulal85k/BlueLink",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }

    val pendingRevoke = deviceToRevoke
    AlertDialog(
        visible = pendingRevoke != null,
        onDismissRequest = { deviceToRevoke = null },
        title = { Text("Revoke Trust?") },
        text = { Text(pendingRevoke?.name ?: "") },
        confirmButton = {
            AlertDialogDefaults.ConfirmButton(
                onClick = {
                    pendingRevoke?.let { onRevokeDevice(it.address) }
                    deviceToRevoke = null
                }
            )
        },
        dismissButton = {
            AlertDialogDefaults.DismissButton(
                onClick = { deviceToRevoke = null }
            )
        }
    )
}

@WearPreviewDevices
@WearPreviewFontScales
@Composable
private fun WearSettingsPreview() {
    BlueLinkWearTheme {
        AppScaffold {
            WearSettingsContent(
                callMode = CallMode.PUSH_TO_TALK,
                authorizedDevices = emptyList(),
                onTogglePtt = {},
                onRevokeDevice = {}
            )
        }
    }
}
