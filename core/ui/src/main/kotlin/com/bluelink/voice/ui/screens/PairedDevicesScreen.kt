package com.bluelink.voice.ui.screens

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bluelink.voice.chat.ChatContactSummary
import com.bluelink.voice.common.BluetoothDeviceModel
import com.bluelink.voice.ui.components.ChatContactRow
import com.bluelink.voice.ui.components.ModernIconBadge
import com.bluelink.voice.ui.components.ModernSectionHeader
import com.bluelink.voice.ui.components.ModernSurfaceCard
import com.bluelink.voice.ui.theme.BlueLinkEmerald
import com.bluelink.voice.ui.viewmodel.VoiceCallViewModel

@Composable
fun PairedDevicesScreen(
    viewModel: VoiceCallViewModel,
    contacts: List<ChatContactSummary>,
    onOpenContactChat: (BluetoothDeviceModel) -> Unit,
    modifier: Modifier = Modifier
) {
    val autoConnectSettings by viewModel.autoConnectSettings.collectAsStateWithLifecycle()
    var searchQuery by remember { mutableStateOf("") }

    val filteredContacts = remember(contacts, searchQuery) {
        val query = searchQuery.trim()
        if (query.isEmpty()) {
            contacts
        } else {
            contacts.filter {
                it.displayName.contains(query, ignoreCase = true) ||
                    it.device.address.contains(query, ignoreCase = true)
            }
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            ModernSectionHeader(
                title = "Paired Contacts",
                count = contacts.size,
                subtitle = "Phones, tablets & watches • Tap to open chat",
                trailing = {
                    FilledTonalButton(
                        onClick = { viewModel.refreshPairedDevices() },
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(imageVector = Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("Refresh", style = MaterialTheme.typography.labelLarge)
                    }
                }
            )
        }

        if (contacts.isNotEmpty()) {
            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search contacts...") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(imageVector = Icons.Default.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(28.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                        unfocusedBorderColor = Color.Transparent
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        item {
            ModernSurfaceCard(
                borderColor = if (autoConnectSettings.isAutoConnectEnabled) {
                    BlueLinkEmerald.copy(alpha = 0.4f)
                } else {
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    ModernIconBadge(
                        icon = Icons.Default.BluetoothConnected,
                        tint = if (autoConnectSettings.isAutoConnectEnabled) BlueLinkEmerald else MaterialTheme.colorScheme.primary,
                        size = 40.dp,
                        iconSize = 20.dp
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = "Auto-Connect Paired Devices",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (autoConnectSettings.isAutoConnectEnabled) {
                                "Automatically links with enabled peers nearby"
                            } else {
                                "Turn on to auto-connect paired peers"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = autoConnectSettings.isAutoConnectEnabled,
                        onCheckedChange = { viewModel.setAutoConnectEnabled(it) }
                    )
                }
            }
        }

        if (contacts.isEmpty()) {
            item {
                ModernSurfaceCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        ModernIconBadge(
                            icon = Icons.Default.Bluetooth,
                            tint = MaterialTheme.colorScheme.primary,
                            size = 54.dp,
                            iconSize = 26.dp,
                            cornerRadius = 18.dp
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = "No Paired Contacts Yet",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Pair your phone with another phone, tablet, or Wear OS watch in the Nearby tab to chat and call offline.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        } else if (filteredContacts.isEmpty()) {
            item {
                ModernSurfaceCard {
                    Text(
                        text = "No paired contacts match \"$searchQuery\".",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp)
                    )
                }
            }
        } else {
            items(filteredContacts, key = { it.device.address }) { contact ->
                ChatContactRow(
                    contact = contact,
                    onOpenChat = { onOpenContactChat(contact.device) },
                    onVoiceCallClick = { viewModel.startCall(contact.device) },
                    onVideoCallClick = { viewModel.startVideoCall(contact.device) },
                    onAutoConnectToggle = { enabled ->
                        viewModel.setDeviceAutoConnectEnabled(contact.device.address, enabled)
                    }
                )
            }
        }
    }
}
