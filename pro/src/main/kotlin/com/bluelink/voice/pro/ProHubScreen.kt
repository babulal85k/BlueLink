package com.bluelink.voice.pro

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Watch
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bluelink.voice.common.BlueLinkAppProvider
import com.bluelink.voice.pro.admin.FirebaseProAdminGateway
import com.bluelink.voice.pro.admin.ProAdminController
import com.bluelink.voice.pro.admin.ProAdminTab
import com.bluelink.voice.pro.find.CoordinateFormat
import com.bluelink.voice.pro.find.ProximityTriggerType
import com.bluelink.voice.pro.find.SavedLocationCategory
import com.bluelink.voice.pro.globaltrack.GlobalTrackTab
import com.bluelink.voice.pro.group.GroupVoiceMode
import com.bluelink.voice.pro.group.LinkQualityTier
import com.bluelink.voice.pro.preferences.NotificationProfile
import com.bluelink.voice.pro.preferences.ProAudioBitrate
import com.bluelink.voice.pro.preferences.ProThemePreset
import com.bluelink.voice.pro.security.SecurityEventType
import com.bluelink.voice.pro.security.TrustedIdentityBackupManager
import com.bluelink.voice.ui.components.ModernIconBadge
import com.bluelink.voice.ui.components.ModernSectionHeader
import com.bluelink.voice.ui.components.ModernSurfaceCard
import com.bluelink.voice.ui.theme.BlueLinkAmber
import com.bluelink.voice.ui.theme.BlueLinkCyan
import com.bluelink.voice.ui.theme.BlueLinkEmerald
import com.bluelink.voice.ui.theme.BlueLinkRose
import com.bluelink.voice.ui.theme.BlueLinkViolet
import com.bluelink.voice.ui.viewmodel.VoiceCallViewModel
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProHubScreen(
    viewModel: VoiceCallViewModel,
    onClose: () -> Unit,
    initialSection: Int = 0
) {
    BackHandler { onClose() }
    val context = LocalContext.current
    val app = context.applicationContext as BlueLinkAppProvider
    val proServices = app.proServices

    val adminController = remember {
        ProAdminController(FirebaseProAdminGateway(context.applicationContext))
    }
    val adminState by adminController.uiState.collectAsStateWithLifecycle()
    val featureConfig = adminState.liveConfig

    LaunchedEffect(Unit) {
        adminController.refreshFeatureConfigOnly()
    }

    var selectedTab by rememberSaveable { mutableIntStateOf(initialSection.coerceIn(0, 5)) }
    val tabs = listOf("Global", "Groups", "Find+", "Vault", "Theme", "Admin")

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("BlueLink Pro", fontWeight = FontWeight.Bold)
                        Surface(
                            shape = CircleShape,
                            color = BlueLinkAmber.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, BlueLinkAmber.copy(alpha = 0.45f))
                        ) {
                            Text(
                                text = "PRO",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = BlueLinkAmber,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        if (proServices == null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "BlueLink Pro Verification Unavailable",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Install the signed BlueLink Pro paid application from Google Play to access Pro features.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (featureConfig.maintenanceMode || featureConfig.maintenanceBanner.isNotBlank()) {
                Surface(
                    color = if (featureConfig.maintenanceMode) BlueLinkRose.copy(alpha = 0.16f) else BlueLinkAmber.copy(alpha = 0.16f),
                    border = BorderStroke(
                        1.dp,
                        if (featureConfig.maintenanceMode) BlueLinkRose.copy(alpha = 0.45f) else BlueLinkAmber.copy(alpha = 0.45f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = featureConfig.maintenanceBanner.ifBlank {
                            "BlueLink Pro Maintenance Mode is active (set by Admin)."
                        },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (featureConfig.maintenanceMode) BlueLinkRose else BlueLinkAmber,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            PrimaryScrollableTabRow(selectedTabIndex = selectedTab, edgePadding = 8.dp) {
                tabs.forEachIndexed { idx, label ->
                    Tab(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        text = { Text(label, maxLines = 1, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
                    )
                }
            }

            when (selectedTab) {
                0 -> if (featureConfig.globalTrackEnabled && !featureConfig.maintenanceMode) {
                    GlobalTrackTab(app = app)
                } else {
                    AdminDisabledFeatureCard(
                        featureName = "Global Track",
                        reason = if (featureConfig.maintenanceMode) "Temporarily paused during Admin Maintenance Mode." else "Disabled by BlueLink Pro Admin."
                    )
                }
                1 -> if (featureConfig.groupCommunicationEnabled && !featureConfig.maintenanceMode) {
                    ProGroupsTab(viewModel = viewModel, proServices = proServices)
                } else {
                    AdminDisabledFeatureCard(
                        featureName = "Multi-Peer Groups",
                        reason = "Disabled by BlueLink Pro Admin."
                    )
                }
                2 -> if (featureConfig.proFindEnabled && !featureConfig.maintenanceMode) {
                    ProFindTab(viewModel = viewModel, proServices = proServices, app = app)
                } else {
                    AdminDisabledFeatureCard(
                        featureName = "Advanced Find+",
                        reason = "Disabled by BlueLink Pro Admin."
                    )
                }
                3 -> if (featureConfig.securityVaultEnabled && !featureConfig.maintenanceMode) {
                    ProSecurityVaultTab(viewModel = viewModel, proServices = proServices)
                } else {
                    AdminDisabledFeatureCard(
                        featureName = "Security Vault",
                        reason = "Disabled by BlueLink Pro Admin."
                    )
                }
                4 -> if (featureConfig.proThemesEnabled && !featureConfig.maintenanceMode) {
                    ProCustomizationTab(viewModel = viewModel, proServices = proServices)
                } else {
                    AdminDisabledFeatureCard(
                        featureName = "Pro Themes & Customization",
                        reason = "Disabled by BlueLink Pro Admin."
                    )
                }
                5 -> ProAdminTab(controller = adminController)
            }
        }
    }
}

@Composable
private fun AdminDisabledFeatureCard(
    featureName: String,
    reason: String
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        ModernSurfaceCard(borderColor = BlueLinkAmber.copy(alpha = 0.45f)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ModernIconBadge(icon = Icons.Default.Lock, tint = BlueLinkAmber)
                Text(
                    text = "$featureName Paused",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = reason,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ProGroupsTab(
    viewModel: VoiceCallViewModel,
    proServices: ProServicesContainer
) {
    val activeGroup by proServices.groupManager.activeGroup.collectAsStateWithLifecycle()
    val invitations by proServices.groupManager.pendingInvitations.collectAsStateWithLifecycle()
    val messages by proServices.groupManager.messages.collectAsStateWithLifecycle()
    val pairedDevices by viewModel.pairedDevices.collectAsStateWithLifecycle()

    var newGroupName by remember { mutableStateOf("") }
    var draftMessage by remember { mutableStateOf("") }
    val context = LocalContext.current

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (invitations.isNotEmpty()) {
            item {
                ModernSectionHeader(
                    title = "Pending Group Invitations",
                    count = invitations.size
                )
            }
            items(invitations, key = { it.groupId }) { invite ->
                ModernSurfaceCard(borderColor = BlueLinkAmber.copy(alpha = 0.45f)) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(invite.groupName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(
                            "Hosted by ${invite.hostName} • Multi-peer E2EE RFCOMM",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { proServices.groupManager.acceptInvitation(invite.groupId) },
                                modifier = Modifier.weight(1f)
                            ) { Text("Accept") }
                            OutlinedButton(
                                onClick = { proServices.groupManager.declineInvitation(invite.groupId) },
                                modifier = Modifier.weight(1f)
                            ) { Text("Decline") }
                        }
                    }
                }
            }
        }

        val group = activeGroup
        if (group == null) {
            item {
                ModernSectionHeader(
                    title = "Multi-Peer Group Communication",
                    subtitle = "Star-topology Bluetooth Classic RFCOMM hub (up to 4 encrypted peers)"
                )
            }
            item {
                ModernSurfaceCard {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = newGroupName,
                            onValueChange = { newGroupName = it },
                            label = { Text("Group Session Name") },
                            placeholder = { Text("e.g., Trail Team Alpha") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                proServices.groupManager.createGroup(newGroupName.ifBlank { "BlueLink Pro Group" })
                                newGroupName = ""
                                Toast.makeText(context, "Multi-peer RFCOMM group host started", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Default.Groups, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Host Encrypted Group Session", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            if (pairedDevices.isNotEmpty()) {
                item {
                    ModernSectionHeader(
                        title = "Join Hosted Group",
                        subtitle = "Connect to a nearby Pro host on the dedicated Group RFCOMM channel"
                    )
                }
                items(pairedDevices.take(5), key = { it.address }) { dev ->
                    ModernSurfaceCard {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(dev.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(dev.address, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            FilledTonalButton(
                                onClick = {
                                    proServices.groupManager.connectToGroupHost(dev.address, dev.name)
                                    Toast.makeText(context, "Connecting to group host ${dev.name}...", Toast.LENGTH_SHORT).show()
                                }
                            ) { Text("Join") }
                        }
                    }
                }
            }
        } else {
            // Active group session header + voice controls
            item {
                ModernSurfaceCard(borderColor = BlueLinkEmerald.copy(alpha = 0.45f)) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ModernIconBadge(icon = Icons.Default.Groups, tint = BlueLinkEmerald)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(group.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text(
                                    "${group.connectedMemberCount} connected • Quality: ${group.aggregateQualityTier.name}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = BlueLinkEmerald
                                )
                            }
                            IconButton(onClick = { proServices.groupManager.probeConnectionQuality() }) {
                                Icon(Icons.Default.Refresh, contentDescription = "Measure link quality")
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!group.isVoiceSessionActive) {
                                Button(
                                    onClick = { proServices.groupManager.startGroupVoiceSession(GroupVoiceMode.PUSH_TO_TALK) },
                                    modifier = Modifier.weight(1f),
                                    colors = ButtonDefaults.buttonColors(containerColor = BlueLinkEmerald, contentColor = Color(0xFF022C22))
                                ) {
                                    Icon(Icons.Default.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Start Group Voice", fontWeight = FontWeight.Bold)
                                }
                            } else {
                                Button(
                                    onClick = { proServices.groupManager.toggleLocalMute() },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        if (group.isLocalMuted) Icons.Default.MicOff else Icons.Default.Mic,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (group.isLocalMuted) "Unmute" else "Mute")
                                }
                                OutlinedButton(
                                    onClick = { proServices.groupManager.stopGroupVoiceSession() },
                                    modifier = Modifier.weight(1f)
                                ) { Text("Stop Voice") }
                            }
                        }

                        OutlinedButton(
                            onClick = { proServices.groupManager.leaveOrEndGroup() },
                            border = BorderStroke(1.dp, BlueLinkRose.copy(alpha = 0.5f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = BlueLinkRose),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (group.isLocalHost) "End Group Session" else "Leave Group")
                        }
                    }
                }
            }

            // Members & per-peer connection quality
            item {
                ModernSectionHeader(
                    title = "Members & Link Quality",
                    count = group.members.size
                )
            }
            items(group.members, key = { it.address }) { member ->
                val tierColor = when (member.quality.tier) {
                    LinkQualityTier.EXCELLENT -> BlueLinkEmerald
                    LinkQualityTier.GOOD -> BlueLinkCyan
                    LinkQualityTier.FAIR -> BlueLinkAmber
                    LinkQualityTier.POOR -> BlueLinkRose
                    LinkQualityTier.DISCONNECTED -> Color(0xFF94A3B8)
                }
                ModernSurfaceCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.SignalCellularAlt,
                            contentDescription = null,
                            tint = tierColor,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "${member.displayName} (${member.role.name})",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                "${member.status.name} • ${member.quality.latencyMs}ms • Loss ${"%.1f".format(member.quality.packetLossPercent)}% • ${if (member.isIdentityVerified) "Verified" else "Unverified"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (group.isLocalHost && member.address != group.hostAddress) {
                            IconButton(onClick = { proServices.groupManager.removeMember(member.address) }) {
                                Icon(Icons.Default.Close, contentDescription = "Remove member", tint = BlueLinkRose)
                            }
                        }
                    }
                }
            }

            // Invite additional paired peers
            if (group.isLocalHost) {
                val invitable = pairedDevices.filter { p -> group.members.none { it.address.equals(p.address, ignoreCase = true) } }
                if (invitable.isNotEmpty()) {
                    item {
                        ModernSectionHeader(title = "Invite Paired Peers", count = invitable.size)
                    }
                    items(invitable.take(4), key = { "inv_${it.address}" }) { peer ->
                        ModernSurfaceCard {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(peer.name, modifier = Modifier.weight(1f), fontWeight = FontWeight.Medium)
                                FilledTonalButton(onClick = { proServices.groupManager.inviteMember(peer.address, peer.name) }) {
                                    Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Invite")
                                }
                            }
                        }
                    }
                }
            }

            // Group messaging
            item {
                ModernSectionHeader(title = "Encrypted Group Chat", count = messages.size)
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = draftMessage,
                        onValueChange = { draftMessage = it },
                        placeholder = { Text("Message group...") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = {
                            if (proServices.groupManager.sendGroupMessage(draftMessage) != null) {
                                draftMessage = ""
                            }
                        }
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send group message", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }

            items(messages.reversed(), key = { it.messageId }) { msg ->
                ModernSurfaceCard {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                if (msg.isFromMe) "You" else msg.senderName,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (msg.isFromMe) BlueLinkCyan else BlueLinkEmerald
                            )
                            Text(
                                formatProTime(msg.timestampMs),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(msg.text, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun ProFindTab(
    viewModel: VoiceCallViewModel,
    proServices: ProServicesContainer,
    app: BlueLinkAppProvider
) {
    val findProState by proServices.proFindManager.state.collectAsStateWithLifecycle()
    val findUiState by app.findRepository.uiState.collectAsStateWithLifecycle()
    val verifiedDevices by viewModel.authorizedDevices.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var newGroupName by remember { mutableStateOf("") }
    var newPinLabel by remember { mutableStateOf("") }
    var selectedRadius by remember { mutableStateOf(150f) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Trusted Contact Groups
        item {
            ModernSectionHeader(
                title = "Trusted Contact Groups",
                count = findProState.contactGroups.size,
                subtitle = "Organize verified contacts with dedicated proximity alerts"
            )
            Spacer(Modifier.height(8.dp))
            ModernSurfaceCard {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newGroupName,
                        onValueChange = { newGroupName = it },
                        label = { Text("New Trusted Group Name") },
                        placeholder = { Text("e.g., Family, Emergency Circle") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            val members = verifiedDevices.map { it.address }.toSet()
                            proServices.proFindManager.createContactGroup(
                                name = newGroupName.ifBlank { "Trusted Circle" },
                                memberAddresses = members,
                                proximityRadiusMeters = selectedRadius
                            )
                            newGroupName = ""
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Create Group (${verifiedDevices.size} verified)")
                    }
                }
            }
        }
        items(findProState.contactGroups, key = { it.id }) { grp ->
            ModernSurfaceCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(grp.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(
                            "${grp.memberAddresses.size} verified member(s) • Alert radius ${grp.proximityRadiusMeters.toInt()}m",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { proServices.proFindManager.deleteContactGroup(grp.id) }) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete group", tint = BlueLinkRose)
                    }
                }
            }
        }

        // Proximity Alert Rules
        item {
            ModernSectionHeader(
                title = "Proximity Alert Rules",
                count = findProState.proximityRules.size,
                subtitle = "Approach & separation geofence thresholds"
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(25f, 50f, 150f, 500f).forEach { radius ->
                    FilterChip(
                        selected = selectedRadius == radius,
                        onClick = { selectedRadius = radius },
                        label = { Text("${radius.toInt()}m") }
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    onClick = {
                        proServices.proFindManager.addProximityRule(
                            targetLabel = "Approach within ${selectedRadius.toInt()}m",
                            targetAddress = null,
                            radiusMeters = selectedRadius,
                            triggerType = ProximityTriggerType.ON_APPROACH
                        )
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("+ Approach Rule") }
                FilledTonalButton(
                    onClick = {
                        proServices.proFindManager.addProximityRule(
                            targetLabel = "Separation > ${selectedRadius.toInt()}m",
                            targetAddress = null,
                            radiusMeters = selectedRadius,
                            triggerType = ProximityTriggerType.ON_SEPARATION
                        )
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("+ Separation Rule") }
            }
        }
        items(findProState.proximityRules, key = { it.id }) { rule ->
            ModernSurfaceCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(rule.targetLabel, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall)
                        Text(
                            "${rule.triggerType.name} • ${rule.radiusMeters.toInt()}m",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { proServices.proFindManager.deleteProximityRule(rule.id) }) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete rule", tint = BlueLinkRose)
                    }
                }
            }
        }

        // Saved Locations / Offline Waypoints
        item {
            ModernSectionHeader(
                title = "Saved Offline Locations",
                count = findProState.savedLocations.size,
                subtitle = "Save current GPS fix as an offline waypoint"
            )
            Spacer(Modifier.height(8.dp))
            ModernSurfaceCard {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newPinLabel,
                        onValueChange = { newPinLabel = it },
                        label = { Text("Waypoint Label") },
                        placeholder = { Text("e.g., Base Camp, Parking Spot") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            val fix = findUiState.localLocation?.snapshot
                            if (fix == null) {
                                Toast.makeText(context, "Acquire a GPS fix in the Find tab first", Toast.LENGTH_SHORT).show()
                            } else {
                                proServices.proFindManager.saveLocation(
                                    label = newPinLabel.ifBlank { "Saved Point" },
                                    latitude = fix.latitude,
                                    longitude = fix.longitude,
                                    category = SavedLocationCategory.MEETING_POINT
                                )
                                newPinLabel = ""
                                Toast.makeText(context, "Offline waypoint saved", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Place, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Save Current GPS Location")
                    }
                }
            }
        }
        items(findProState.savedLocations, key = { it.id }) { loc ->
            ModernSurfaceCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.MyLocation, contentDescription = null, tint = BlueLinkCyan, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(loc.label, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                        Text(
                            proServices.proFindManager.formatCoordinates(loc.latitude, loc.longitude),
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { proServices.proFindManager.deleteSavedLocation(loc.id) }) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete saved location", tint = BlueLinkRose)
                    }
                }
            }
        }

        // Enhanced Offline Map Controls
        item {
            ModernSectionHeader(
                title = "Enhanced Offline Map Controls",
                subtitle = "Customize MapLibre HUD overlays & coordinate format"
            )
            Spacer(Modifier.height(8.dp))
            ModernSurfaceCard {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ProSwitchRow(
                        title = "Show Saved Waypoint Pins",
                        checked = findProState.mapControls.showSavedLocations,
                        onCheckedChange = { v -> proServices.proFindManager.updateMapControls { it.copy(showSavedLocations = v) } }
                    )
                    ProSwitchRow(
                        title = "Show Local Breadcrumb Trail",
                        checked = findProState.mapControls.showHistoryBreadcrumbs,
                        onCheckedChange = { v -> proServices.proFindManager.updateMapControls { it.copy(showHistoryBreadcrumbs = v) } }
                    )
                    ProSwitchRow(
                        title = "Show Proximity Radius Ring",
                        checked = findProState.mapControls.showProximityRadiusRing,
                        onCheckedChange = { v -> proServices.proFindManager.updateMapControls { it.copy(showProximityRadiusRing = v) } }
                    )
                    ProSwitchRow(
                        title = "Use DMS Coordinates (Deg/Min/Sec)",
                        checked = findProState.mapControls.coordinateFormat == CoordinateFormat.DMS,
                        onCheckedChange = { dms ->
                            proServices.proFindManager.updateMapControls {
                                it.copy(coordinateFormat = if (dms) CoordinateFormat.DMS else CoordinateFormat.DECIMAL_DEGREES)
                            }
                        }
                    )
                }
            }
        }

        // Opt-In Local Location History with User-Controlled Deletion
        item {
            ModernSectionHeader(
                title = "Local Location History (Opt-In)",
                count = findProState.locationHistory.size,
                subtitle = "Stored on-device only when you explicitly consent; zero cloud sync"
            )
            Spacer(Modifier.height(8.dp))
            ModernSurfaceCard {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ProSwitchRow(
                        title = "Enable Local Breadcrumb Recording",
                        checked = findProState.isHistoryConsentEnabled,
                        onCheckedChange = { proServices.proFindManager.setHistoryConsentEnabled(it) }
                    )
                    if (findProState.locationHistory.isNotEmpty()) {
                        OutlinedButton(
                            onClick = { proServices.proFindManager.clearAllLocationHistory() },
                            border = BorderStroke(1.dp, BlueLinkRose.copy(alpha = 0.5f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = BlueLinkRose),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Delete All Local Location History")
                        }
                    }
                }
            }
        }
        items(findProState.locationHistory.take(15), key = { it.id }) { entry ->
            ModernSurfaceCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(entry.subjectName, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall)
                        Text(
                            "${proServices.proFindManager.formatCoordinates(entry.latitude, entry.longitude)} • ${formatProTime(entry.timestampMs)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { proServices.proFindManager.deleteHistoryEntry(entry.id) }) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete history entry", tint = BlueLinkRose)
                    }
                }
            }
        }
    }
}

@Composable
private fun ProSecurityVaultTab(
    viewModel: VoiceCallViewModel,
    proServices: ProServicesContainer
) {
    val auditEvents by proServices.securityAuditLog.events.collectAsStateWithLifecycle()
    val pendingMigrations by proServices.backupManager.pendingMigrations.collectAsStateWithLifecycle()
    val verifiedDevices by viewModel.authorizedDevices.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var backupPassphrase by remember { mutableStateOf("") }
    var exportedBundle by remember { mutableStateOf<String?>(null) }
    var importBundleInput by remember { mutableStateOf("") }
    var compareFpA by remember { mutableStateOf("") }
    var compareFpB by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Encrypted Backup / Safe Free -> Pro Migration
        item {
            ModernSectionHeader(
                title = "Encrypted Trust Backup & Safe Migration",
                subtitle = "PBKDF2-SHA256 + AES-256-GCM • Public identities only (private & session keys never exported)"
            )
            Spacer(Modifier.height(8.dp))
            ModernSurfaceCard {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = backupPassphrase,
                        onValueChange = { backupPassphrase = it },
                        label = { Text("Backup Passphrase (min 8 chars)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            try {
                                val bundle = proServices.backupManager.exportEncryptedBackup(
                                    passphrase = backupPassphrase,
                                    verifiedDevices = verifiedDevices
                                )
                                exportedBundle = bundle
                                proServices.securityAuditLog.record(
                                    type = SecurityEventType.BACKUP_EXPORTED,
                                    peerName = "Local Trust Vault",
                                    detail = "Exported ${verifiedDevices.size} public identity record(s)"
                                )
                                val clipboard = context.getSystemService(ClipboardManager::class.java)
                                clipboard?.setPrimaryClip(ClipData.newPlainText("BlueLink Encrypted Trust Backup", bundle))
                                Toast.makeText(context, "Encrypted backup copied (${verifiedDevices.size} records)", Toast.LENGTH_SHORT).show()
                            } catch (e: Exception) {
                                Toast.makeText(context, e.message ?: "Export failed", Toast.LENGTH_SHORT).show()
                            }
                        },
                        enabled = backupPassphrase.length >= TrustedIdentityBackupManager.MIN_PASSPHRASE_LENGTH,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Export Encrypted Trusted Contacts")
                    }

                    if (exportedBundle != null) {
                        Text(
                            text = "Encrypted bundle generated (${exportedBundle!!.length} chars) & copied to clipboard.",
                            style = MaterialTheme.typography.labelSmall,
                            color = BlueLinkEmerald
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

                    OutlinedTextField(
                        value = importBundleInput,
                        onValueChange = { importBundleInput = it },
                        label = { Text("Paste Encrypted Backup / Migration Bundle") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                    FilledTonalButton(
                        onClick = {
                            try {
                                val result = proServices.backupManager.importEncryptedBackupForValidation(
                                    passphrase = backupPassphrase,
                                    bundleText = importBundleInput
                                )
                                proServices.securityAuditLog.record(
                                    type = SecurityEventType.BACKUP_IMPORTED,
                                    peerName = result.sourceEdition,
                                    detail = "Staged ${result.importedPendingContacts.size} contact(s) for cryptographic validation"
                                )
                                importBundleInput = ""
                                Toast.makeText(
                                    context,
                                    "Staged ${result.importedPendingContacts.size} contact(s). Cryptographic validation required on connect.",
                                    Toast.LENGTH_LONG
                                ).show()
                            } catch (e: Exception) {
                                Toast.makeText(context, e.message ?: "Import failed", Toast.LENGTH_SHORT).show()
                            }
                        },
                        enabled = backupPassphrase.length >= TrustedIdentityBackupManager.MIN_PASSPHRASE_LENGTH && importBundleInput.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Import for Cryptographic Validation")
                    }
                }
            }
        }

        // Pending Migrated Contacts (NEVER auto-trusted)
        if (pendingMigrations.isNotEmpty()) {
            item {
                ModernSectionHeader(
                    title = "Pending Migration Validation",
                    count = pendingMigrations.size,
                    subtitle = "Imported contacts are NEVER auto-trusted until live ECDH key matches"
                )
            }
            items(pendingMigrations, key = { it.address }) { pending ->
                ModernSurfaceCard(borderColor = BlueLinkAmber.copy(alpha = 0.45f)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(pending.displayName, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Expected FP: ${pending.expectedFingerprintHex}",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = { proServices.backupManager.dismissPendingMigration(pending.address) }) {
                            Icon(Icons.Default.Close, contentDescription = "Dismiss pending migration")
                        }
                    }
                }
            }
        }

        // Identity Fingerprint Comparator
        item {
            ModernSectionHeader(
                title = "Identity Fingerprint Comparator",
                subtitle = "Compare two public SHA-256 identity fingerprints chunk by chunk"
            )
            Spacer(Modifier.height(8.dp))
            ModernSurfaceCard {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = compareFpA,
                        onValueChange = { compareFpA = it },
                        label = { Text("Fingerprint A") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = compareFpB,
                        onValueChange = { compareFpB = it },
                        label = { Text("Fingerprint B") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (compareFpA.isNotBlank() && compareFpB.isNotBlank()) {
                        val cmp = TrustedIdentityBackupManager.compareFingerprints(compareFpA, compareFpB)
                        Text(
                            text = if (cmp.isExactMatch) {
                                "EXACT MATCH (${cmp.chunks.size}/${cmp.chunks.size} chunks identical)"
                            } else {
                                val mismatched = cmp.chunks.count { !it.matches }
                                "MISMATCH ($mismatched chunk(s) differ — DO NOT TRUST)"
                            },
                            color = if (cmp.isExactMatch) BlueLinkEmerald else BlueLinkRose,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }

        // Verification & Security Event History
        item {
            ModernSectionHeader(
                title = "Security & Verification History",
                count = auditEvents.size,
                subtitle = "Local audit log of verification, mismatch, revocation & backup events"
            )
        }
        if (auditEvents.isEmpty()) {
            item {
                ModernSurfaceCard {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Default.History, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            "No security events recorded yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(auditEvents.take(30), key = { it.id }) { ev ->
                val accent = when (ev.type) {
                    SecurityEventType.SAS_VERIFIED,
                    SecurityEventType.MIGRATION_VALIDATED -> BlueLinkEmerald
                    SecurityEventType.IDENTITY_CHANGED,
                    SecurityEventType.SAS_REJECTED,
                    SecurityEventType.TRUST_REVOKED -> BlueLinkRose
                    else -> BlueLinkCyan
                }
                ModernSurfaceCard(borderColor = accent.copy(alpha = 0.30f)) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(ev.type.title, fontWeight = FontWeight.Bold, color = accent, style = MaterialTheme.typography.labelLarge)
                            Text(formatProTime(ev.timestampMs), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(ev.peerName, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                        if (ev.detail.isNotBlank()) {
                            Text(ev.detail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProCustomizationTab(
    viewModel: VoiceCallViewModel,
    proServices: ProServicesContainer
) {
    val customState by proServices.customizationStore.state.collectAsStateWithLifecycle()
    val verifiedDevices by viewModel.authorizedDevices.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Pro Interface Themes
        item {
            ModernSectionHeader(
                title = "Pro Interface Themes",
                subtitle = "Live-switching themes exclusive to BlueLink Pro"
            )
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ProThemePreset.entries.forEach { preset ->
                    val selected = customState.themePreset == preset
                    ModernSurfaceCard(
                        onClick = { proServices.customizationStore.setThemePreset(preset) },
                        borderColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Palette,
                                contentDescription = null,
                                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(preset.displayName, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                                Text(preset.description, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (selected) {
                                Icon(Icons.Default.CheckCircle, contentDescription = "Selected", tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        }

        // Notification Profiles
        item {
            ModernSectionHeader(
                title = "Custom Notification Profiles",
                subtitle = "Tailor call & message alerts for field, stealth, or quiet use"
            )
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                NotificationProfile.entries.forEach { profile ->
                    val selected = customState.notificationProfile == profile
                    ModernSurfaceCard(
                        onClick = {
                            proServices.customizationStore.setNotificationProfile(profile)
                            proServices.pushWearProSyncSnapshot()
                        },
                        borderColor = if (selected) BlueLinkEmerald else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(profile.displayName, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                                Text(profile.description, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (selected) {
                                Icon(Icons.Default.CheckCircle, contentDescription = "Active", tint = BlueLinkEmerald)
                            }
                        }
                    }
                }
            }
        }

        // Advanced Call Preferences
        item {
            ModernSectionHeader(
                title = "Advanced Call Preferences",
                subtitle = "Opus bitrate, audio routing & low-latency tuning"
            )
            Spacer(Modifier.height(8.dp))
            ModernSurfaceCard {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ProAudioBitrate.entries.forEach { bitrate ->
                            FilterChip(
                                selected = customState.audioBitrate == bitrate,
                                onClick = { proServices.customizationStore.setAudioBitrate(bitrate) },
                                label = { Text(bitrate.label) }
                            )
                        }
                    }
                    ProSwitchRow(
                        title = "Auto-Enable Speakerphone on Calls",
                        checked = customState.autoSpeakerphoneOnCall,
                        onCheckedChange = { proServices.customizationStore.setAutoSpeakerphoneOnCall(it) }
                    )
                    ProSwitchRow(
                        title = "Low-Latency Opus Jitter Buffer",
                        checked = customState.lowLatencyJitterBuffer,
                        onCheckedChange = { proServices.customizationStore.setLowLatencyJitterBuffer(it) }
                    )
                }
            }
        }

        // Wear OS Pro Sync & Shortcuts
        item {
            ModernSectionHeader(
                title = "Wear OS Pro Sync & Shortcuts",
                subtitle = "Pin verified contacts and sync offline to BlueLink Pro on your watch"
            )
            Spacer(Modifier.height(8.dp))
            ModernSurfaceCard {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ModernIconBadge(icon = Icons.Default.Watch, tint = BlueLinkViolet)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Paid App Integrity", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                            Text(
                                "${proServices.entitlementReport.applicationId} • ${proServices.entitlementReport.installerTrustSource.name}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Button(
                        onClick = {
                            val synced = proServices.pushWearProSyncSnapshot()
                            Toast.makeText(
                                context,
                                if (synced) "Synced shortcuts & profile to connected watch" else "Connect your Wear OS Pro watch over Bluetooth to sync",
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Sync Now with Wear OS Pro")
                    }
                }
            }
        }

        if (verifiedDevices.isNotEmpty()) {
            items(verifiedDevices, key = { "pin_${it.address}" }) { dev ->
                val isPinned = customState.pinnedShortcutAddresses.contains(dev.address.uppercase())
                ModernSurfaceCard {
                    ProSwitchRow(
                        title = "Pin ${dev.name} to Watch Shortcuts",
                        checked = isPinned,
                        onCheckedChange = { pinned ->
                            proServices.customizationStore.setPinnedShortcut(dev.address, pinned)
                            proServices.pushWearProSyncSnapshot()
                        },
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ProSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

private fun formatProTime(timestampMs: Long): String {
    if (timestampMs <= 0L) return ""
    return DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, Locale.getDefault())
        .format(Date(timestampMs))
}
