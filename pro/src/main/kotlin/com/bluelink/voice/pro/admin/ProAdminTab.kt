package com.bluelink.voice.pro.admin

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Publish
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bluelink.voice.ui.components.ModernIconBadge
import com.bluelink.voice.ui.components.ModernSectionHeader
import com.bluelink.voice.ui.components.ModernSurfaceCard
import com.bluelink.voice.ui.theme.BlueLinkAmber
import com.bluelink.voice.ui.theme.BlueLinkCyan
import com.bluelink.voice.ui.theme.BlueLinkEmerald
import com.bluelink.voice.ui.theme.BlueLinkRose
import com.bluelink.voice.ui.theme.BlueLinkViolet
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ProAdminTab(
    controller: ProAdminController
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by controller.uiState.collectAsStateWithLifecycle()

    var draftConfig by remember(state.liveConfig) { mutableStateOf(state.liveConfig) }
    var targetIdentifier by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        controller.verifyAdminAndLoadAll()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Admin RBAC Header Card
        item {
            val isAuthorized = state.accessState == AdminAccessState.ADMIN_AUTHORIZED
            val accent = when (state.accessState) {
                AdminAccessState.ADMIN_AUTHORIZED -> BlueLinkEmerald
                AdminAccessState.CHECKING -> BlueLinkCyan
                AdminAccessState.NOT_SIGNED_IN -> BlueLinkAmber
                AdminAccessState.UNAUTHORIZED_NON_ADMIN -> BlueLinkRose
            }
            ModernSurfaceCard(borderColor = accent.copy(alpha = 0.45f)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ModernIconBadge(icon = Icons.Default.AdminPanelSettings, tint = accent)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("BlueLink Pro Admin Console", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                text = when (state.accessState) {
                                    AdminAccessState.ADMIN_AUTHORIZED -> "Verified Super Admin • ${state.adminEmail ?: state.adminUid}"
                                    AdminAccessState.CHECKING -> "Verifying server bluelinkAdmin claim..."
                                    AdminAccessState.NOT_SIGNED_IN -> "Sign in on Global Track tab first"
                                    AdminAccessState.UNAUTHORIZED_NON_ADMIN -> "Restricted: Server bluelinkAdmin claim required"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = accent
                            )
                        }
                        IconButton(
                            onClick = { scope.launch { controller.verifyAdminAndLoadAll() } },
                            enabled = !state.isBusy
                        ) {
                            if (state.isBusy) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Default.Refresh, contentDescription = "Refresh admin state")
                            }
                        }
                    }

                    if (!isAuthorized) {
                        val currentUid = try { FirebaseAuth.getInstance().currentUser?.uid } catch (_: Exception) { null }
                        val currentEmail = try { FirebaseAuth.getInstance().currentUser?.email } catch (_: Exception) { null }
                        Text(
                            text = "Admin controls are enforced strictly by Firebase Auth custom claims (bluelinkAdmin=true) and Cloud Functions. No client toggle can self-escalate.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (currentUid != null) {
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Current account: ${currentEmail ?: "Anonymous"}\nUID: $currentUid\nBootstrap: node scripts/set-admin-claim.js ${currentEmail ?: currentUid}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        if (state.accessState != AdminAccessState.ADMIN_AUTHORIZED) {
            return@LazyColumn
        }

        // Section 1: Remote Pro Feature Activation & Kill Switches
        item {
            ModernSectionHeader(
                title = "Pro Feature Activation & Control",
                subtitle = "Live global feature switches enforced across BlueLink Pro clients"
            )
            Spacer(Modifier.height(8.dp))
            ModernSurfaceCard {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AdminSwitchRow("Global Track (Master Switch)", draftConfig.globalTrackEnabled) {
                        draftConfig = draftConfig.copy(globalTrackEnabled = it)
                    }
                    AdminSwitchRow("People Tracking (Pro-to-Pro)", draftConfig.peopleTrackingEnabled) {
                        draftConfig = draftConfig.copy(peopleTrackingEnabled = it)
                    }
                    AdminSwitchRow("My Devices & Lost Mode", draftConfig.myDevicesEnabled) {
                        draftConfig = draftConfig.copy(myDevicesEnabled = it)
                    }
                    AdminSwitchRow("Geofencing & Location Alerts", draftConfig.geofencingEnabled) {
                        draftConfig = draftConfig.copy(geofencingEnabled = it)
                    }
                    AdminSwitchRow("Allow Opt-In Location History", draftConfig.locationHistoryAllowed) {
                        draftConfig = draftConfig.copy(locationHistoryAllowed = it)
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                    AdminSwitchRow("Multi-Peer Group Communication", draftConfig.groupCommunicationEnabled) {
                        draftConfig = draftConfig.copy(groupCommunicationEnabled = it)
                    }
                    AdminSwitchRow("Advanced Find+ Tools", draftConfig.proFindEnabled) {
                        draftConfig = draftConfig.copy(proFindEnabled = it)
                    }
                    AdminSwitchRow("Security Vault & Encrypted Backup", draftConfig.securityVaultEnabled) {
                        draftConfig = draftConfig.copy(securityVaultEnabled = it)
                    }
                    AdminSwitchRow("Pro Interface Themes", draftConfig.proThemesEnabled) {
                        draftConfig = draftConfig.copy(proThemesEnabled = it)
                    }
                    AdminSwitchRow("Wear OS Pro Sync & Shortcuts", draftConfig.wearProSyncEnabled) {
                        draftConfig = draftConfig.copy(wearProSyncEnabled = it)
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                    AdminSwitchRow("Maintenance Mode", draftConfig.maintenanceMode) {
                        draftConfig = draftConfig.copy(maintenanceMode = it)
                    }
                    OutlinedTextField(
                        value = draftConfig.maintenanceBanner,
                        onValueChange = { draftConfig = draftConfig.copy(maintenanceBanner = it) },
                        label = { Text("Broadcast / Maintenance Banner (Optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            scope.launch {
                                val res = controller.publishFeatureConfig(draftConfig)
                                Toast.makeText(
                                    context,
                                    res.exceptionOrNull()?.message ?: "Published Pro feature controls",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        enabled = !state.isBusy,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Publish, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Publish Feature Controls", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Section 2: Activate / Revoke Pro Entitlement by Email or UID
        item {
            ModernSectionHeader(
                title = "User Pro Activation & Control",
                count = state.users.size,
                subtitle = "Grant or revoke server-verified bluelinkPro claims by Email or UID"
            )
            Spacer(Modifier.height(8.dp))
            ModernSurfaceCard {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = targetIdentifier,
                        onValueChange = { targetIdentifier = it },
                        label = { Text("User Email or Firebase UID") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                val input = targetIdentifier.trim()
                                scope.launch {
                                    val res = controller.setUserProStatus(
                                        targetEmail = if (input.contains("@")) input else null,
                                        targetUid = if (!input.contains("@")) input else null,
                                        enablePro = true
                                    )
                                    Toast.makeText(
                                        context,
                                        res.exceptionOrNull()?.message ?: "Pro activated for $input",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            },
                            enabled = !state.isBusy && targetIdentifier.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(containerColor = BlueLinkEmerald, contentColor = Color(0xFF022C22)),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Activate Pro", fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = {
                                val input = targetIdentifier.trim()
                                scope.launch {
                                    val res = controller.setUserProStatus(
                                        targetEmail = if (input.contains("@")) input else null,
                                        targetUid = if (!input.contains("@")) input else null,
                                        enablePro = false
                                    )
                                    Toast.makeText(
                                        context,
                                        res.exceptionOrNull()?.message ?: "Pro revoked for $input",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            },
                            enabled = !state.isBusy && targetIdentifier.isNotBlank(),
                            border = BorderStroke(1.dp, BlueLinkRose.copy(alpha = 0.55f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = BlueLinkRose),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Block, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Revoke Pro")
                        }
                    }
                }
            }
        }

        // Registered Firebase Users List
        items(state.users, key = { it.uid }) { user ->
            ModernSurfaceCard(
                borderColor = if (user.isPro) BlueLinkEmerald.copy(alpha = 0.35f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (user.isAdmin) Icons.Default.AdminPanelSettings else if (user.isPro) Icons.Default.VerifiedUser else Icons.Default.Person,
                            contentDescription = null,
                            tint = if (user.isAdmin) BlueLinkViolet else if (user.isPro) BlueLinkEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = user.email.ifBlank { if (user.isAnonymous) "Anonymous User" else user.uid },
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = "UID: ${user.uid}",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        AdminBadge(
                            text = when {
                                user.disabled -> "SUSPENDED"
                                user.isAdmin -> "ADMIN"
                                user.isPro -> "PRO ACTIVE"
                                else -> "INACTIVE"
                            },
                            color = when {
                                user.disabled -> BlueLinkRose
                                user.isAdmin -> BlueLinkViolet
                                user.isPro -> BlueLinkEmerald
                                else -> BlueLinkAmber
                            }
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = {
                                scope.launch {
                                    controller.setUserProStatus(targetUid = user.uid, enablePro = !user.isPro)
                                }
                            },
                            enabled = !state.isBusy,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(if (user.isPro) "Revoke Pro" else "Activate Pro", fontSize = 12.sp)
                        }
                        if (!user.isAdmin) {
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        controller.setUserProStatus(
                                            targetUid = user.uid,
                                            enablePro = user.isPro,
                                            disableAccount = !user.disabled
                                        )
                                    }
                                },
                                enabled = !state.isBusy,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(if (user.disabled) "Unsuspend" else "Suspend", fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }

        // Section 3: Server Admin Audit Trail
        item {
            ModernSectionHeader(
                title = "Admin Audit Trail",
                count = state.auditEntries.size,
                subtitle = "Immutable server-side record of feature & entitlement changes"
            )
        }
        if (state.auditEntries.isEmpty()) {
            item {
                ModernSurfaceCard {
                    Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.History, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(8.dp))
                        Text("No admin audit events recorded yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        } else {
            items(state.auditEntries, key = { it.id }) { ev ->
                ModernSurfaceCard {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(ev.action, fontWeight = FontWeight.Bold, color = BlueLinkCyan, style = MaterialTheme.typography.labelLarge)
                            Text(formatAdminTime(ev.timestampMs), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text("Target: ${ev.target} • By: ${ev.adminEmail}", style = MaterialTheme.typography.labelSmall)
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
private fun AdminSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(end = 10.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun AdminBadge(text: String, color: Color) {
    Surface(
        shape = CircleShape,
        color = color.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.4f))
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            fontWeight = FontWeight.Bold,
            fontSize = 10.sp,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}

private fun formatAdminTime(ts: Long): String {
    if (ts <= 0L) return ""
    return DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, Locale.getDefault())
        .format(Date(ts))
}
