package com.bluelink.voice.pro.globaltrack

import android.os.Build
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
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Login
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Refresh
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bluelink.voice.common.BlueLinkAppProvider
import com.bluelink.voice.pro.ProEntitlementVerifier
import com.bluelink.voice.pro.auth.ProAuthFlowScreen
import com.bluelink.voice.ui.components.ModernIconBadge
import com.bluelink.voice.ui.components.ModernSectionHeader
import com.bluelink.voice.ui.components.ModernSurfaceCard
import com.bluelink.voice.ui.theme.BlueLinkAmber
import com.bluelink.voice.ui.theme.BlueLinkCyan
import com.bluelink.voice.ui.theme.BlueLinkEmerald
import com.bluelink.voice.ui.theme.BlueLinkRose
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@Composable
fun GlobalTrackTab(
    app: BlueLinkAppProvider
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val backend = remember { FirebaseGlobalTrackBackend(context.applicationContext) }
    val controller = remember { GlobalTrackController(backend = backend) }
    val state by controller.uiState.collectAsStateWithLifecycle()
    val findState by app.findRepository.uiState.collectAsStateWithLifecycle()

    val isFirebaseReady = remember { backend.isConfigured() }
    var firebaseUser by remember {
        mutableStateOf<FirebaseUser?>(if (isFirebaseReady) FirebaseAuth.getInstance().currentUser else null)
    }

    var emailInput by remember { mutableStateOf("") }
    var passwordInput by remember { mutableStateOf("") }
    var authBusy by remember { mutableStateOf(false) }
    var authMessage by remember { mutableStateOf<String?>(null) }

    var inviteTargetUid by remember { mutableStateOf("") }
    var geofenceLabel by remember { mutableStateOf("") }
    var showDeleteAccountDialog by remember { mutableStateOf(false) }
    var showFullAccountFlow by remember { mutableStateOf(false) }

    if (showFullAccountFlow) {
        ProAuthFlowScreen(
            onContinueOffline = { showFullAccountFlow = false },
            onOpenGlobalTrack = { showFullAccountFlow = false }
        )
        return
    }

    if (isFirebaseReady) {
        DisposableEffect(Unit) {
            val auth = FirebaseAuth.getInstance()
            val listener = FirebaseAuth.AuthStateListener { fa ->
                firebaseUser = fa.currentUser
            }
            auth.addAuthStateListener(listener)
            onDispose { auth.removeAuthStateListener(listener) }
        }
    }

    LaunchedEffect(firebaseUser?.uid) {
        val user = firebaseUser
        if (user != null) {
            val display = user.displayName?.takeIf { it.isNotBlank() }
                ?: user.email?.substringBefore("@")
                ?: "Pro User"
            controller.authenticateAndVerifyPro(
                VerifiedProAccount(
                    uid = user.uid,
                    displayName = display,
                    proHandle = display.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "").take(20).ifBlank { "prouser" },
                    hasServerProClaim = false, // Always verified server-side from Firebase ID token claims
                    packageId = ProEntitlementVerifier.PRO_APPLICATION_ID
                )
            )
        }
    }

    val statusColor = when (state.entitlementState) {
        GlobalTrackEntitlementState.ENTITLED_PRO -> BlueLinkEmerald
        GlobalTrackEntitlementState.VERIFYING_ENTITLEMENT -> BlueLinkCyan
        GlobalTrackEntitlementState.DENIED_UNENTITLED -> BlueLinkRose
        GlobalTrackEntitlementState.SIGNED_OUT,
        GlobalTrackEntitlementState.FIREBASE_NOT_CONFIGURED -> BlueLinkAmber
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Firebase Account & Server Entitlement Card
        item {
            ModernSurfaceCard(borderColor = statusColor.copy(alpha = 0.45f)) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ModernIconBadge(
                            icon = if (state.entitlementState == GlobalTrackEntitlementState.ENTITLED_PRO) {
                                Icons.Default.CloudDone
                            } else {
                                Icons.Default.Public
                            },
                            tint = statusColor
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Global Track (Pro Exclusive)",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = when (state.entitlementState) {
                                    GlobalTrackEntitlementState.ENTITLED_PRO ->
                                        "Server Pro Entitlement Verified • AES-256-GCM"
                                    GlobalTrackEntitlementState.FIREBASE_NOT_CONFIGURED ->
                                        "Firebase not configured (add pro/google-services.json)"
                                    GlobalTrackEntitlementState.SIGNED_OUT ->
                                        "Sign in with Firebase Auth to access Global Track"
                                    GlobalTrackEntitlementState.VERIFYING_ENTITLEMENT ->
                                        "Checking server-signed Pro custom claim..."
                                    GlobalTrackEntitlementState.DENIED_UNENTITLED ->
                                        "Signed in • Awaiting Play Integrity Pro claim verification"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = statusColor
                            )
                        }
                        if (firebaseUser != null) {
                            IconButton(
                                onClick = {
                                    val user = firebaseUser ?: return@IconButton
                                    scope.launch {
                                        val display = user.displayName?.takeIf { it.isNotBlank() }
                                            ?: user.email?.substringBefore("@")
                                            ?: "Pro User"
                                        val res = controller.authenticateAndVerifyPro(
                                            VerifiedProAccount(
                                                uid = user.uid,
                                                displayName = display,
                                                proHandle = display.lowercase(Locale.US).take(20),
                                                hasServerProClaim = false,
                                                packageId = ProEntitlementVerifier.PRO_APPLICATION_ID
                                            )
                                        )
                                        Toast.makeText(
                                            context,
                                            res.exceptionOrNull()?.message ?: "Pro entitlement verified",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = "Refresh Pro entitlement")
                            }
                        }
                    }

                    if (isFirebaseReady && firebaseUser == null) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                        Button(
                            onClick = { showFullAccountFlow = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.AccountCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Open Pro Account Login (Email / Google / Reset)")
                        }
                        OutlinedTextField(
                            value = emailInput,
                            onValueChange = { emailInput = it },
                            label = { Text("Email") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = passwordInput,
                            onValueChange = { passwordInput = it },
                            label = { Text("Password (min 6 chars)") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    scope.launch {
                                        authBusy = true
                                        authMessage = null
                                        try {
                                            FirebaseAuth.getInstance()
                                                .signInWithEmailAndPassword(emailInput.trim(), passwordInput)
                                                .await()
                                            passwordInput = ""
                                            authMessage = "Signed in successfully"
                                        } catch (e: Exception) {
                                            authMessage = e.message ?: "Sign-in failed"
                                        } finally {
                                            authBusy = false
                                        }
                                    }
                                },
                                enabled = !authBusy && emailInput.isNotBlank() && passwordInput.length >= 6,
                                modifier = Modifier.weight(1f)
                            ) {
                                if (authBusy) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Default.Login, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Sign In")
                                }
                            }
                            FilledTonalButton(
                                onClick = {
                                    scope.launch {
                                        authBusy = true
                                        authMessage = null
                                        try {
                                            FirebaseAuth.getInstance()
                                                .createUserWithEmailAndPassword(emailInput.trim(), passwordInput)
                                                .await()
                                            passwordInput = ""
                                            authMessage = "Pro account created & signed in"
                                        } catch (e: Exception) {
                                            authMessage = e.message ?: "Account creation failed"
                                        } finally {
                                            authBusy = false
                                        }
                                    }
                                },
                                enabled = !authBusy && emailInput.isNotBlank() && passwordInput.length >= 6,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Create Account")
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    authBusy = true
                                    authMessage = null
                                    try {
                                        FirebaseAuth.getInstance().signInAnonymously().await()
                                        authMessage = "Signed in anonymously"
                                    } catch (e: Exception) {
                                        authMessage = e.message ?: "Anonymous sign-in failed"
                                    } finally {
                                        authBusy = false
                                    }
                                }
                            },
                            enabled = !authBusy,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.AccountCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Continue with Anonymous Session")
                        }
                        if (!authMessage.isNullOrBlank()) {
                            Text(
                                text = authMessage!!,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else if (firebaseUser != null) {
                        val user = firebaseUser!!
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.VerifiedUser,
                                    contentDescription = null,
                                    tint = statusColor,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = user.email ?: if (user.isAnonymous) "Anonymous Account" else "Signed-In Account",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "UID: ${user.uid}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = FontFamily.Monospace,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        FirebaseAuth.getInstance().signOut()
                                        Toast.makeText(context, "Signed out", Toast.LENGTH_SHORT).show()
                                    }
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = "Sign out")
                                }
                            }
                        }
                    }

                    Text(
                        text = "Adaptive Scheduler: ${state.activeUpdateProfile.label} • End-to-end AES-256-GCM encrypted before cloud storage. BlueLink Free cannot access Global Track.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Global Location Sharing", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Switch(
                            checked = state.isSharingEnabled,
                            onCheckedChange = { controller.setSharingEnabled(it) }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                            Text("Optional Location History (OFF by default)", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text("Encrypted on-device before cloud storage; delete anytime", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = state.isLocationHistoryEnabled,
                            onCheckedChange = { controller.setLocationHistoryEnabled(it) }
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                val fix = findState.localLocation?.snapshot
                                if (fix == null) {
                                    Toast.makeText(context, "Acquire GPS fix in Find tab first", Toast.LENGTH_SHORT).show()
                                } else {
                                    scope.launch {
                                        val res = controller.publishOwnLocation(
                                            deviceId = "android_${Build.MODEL.replace(" ", "_")}",
                                            deviceName = Build.MODEL,
                                            deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}",
                                            latitude = fix.latitude,
                                            longitude = fix.longitude,
                                            accuracyMeters = fix.accuracyMeters,
                                            speedMps = fix.speedMps,
                                            batteryPercent = 100,
                                            isCharging = false
                                        )
                                        Toast.makeText(
                                            context,
                                            res.exceptionOrNull()?.message ?: "Encrypted location published",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                            },
                            enabled = state.entitlementState == GlobalTrackEntitlementState.ENTITLED_PRO,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.GpsFixed, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Sync Location")
                        }

                        OutlinedButton(
                            onClick = { showDeleteAccountDialog = true },
                            enabled = state.entitlementState == GlobalTrackEntitlementState.ENTITLED_PRO,
                            border = BorderStroke(1.dp, BlueLinkRose.copy(alpha = 0.5f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = BlueLinkRose),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.DeleteForever, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Delete Cloud")
                        }
                    }
                }
            }
        }

        // My Devices (Owner-Only + Lost Mode Last-Known Location)
        item {
            ModernSectionHeader(
                title = "My Devices (Owner-Only)",
                count = state.myDevices.size,
                subtitle = "Registered Pro devices & lost-device last-known location"
            )
        }
        if (state.myDevices.isEmpty()) {
            item {
                ModernSurfaceCard {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Default.Devices, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            "No cloud-registered devices yet. Sign in on BlueLink Pro and sync location to register this device.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(state.myDevices, key = { it.deviceId }) { dev ->
                ModernSurfaceCard(borderColor = if (dev.isLostMode) BlueLinkRose.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(dev.deviceName, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                                Text(dev.deviceModel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            FreshnessBadge(dev.freshness)
                        }
                        if (dev.latitude != null && dev.longitude != null) {
                            Text(
                                text = String.format(Locale.US, "%.5f, %.5f • Battery %d%%", dev.latitude, dev.longitude, dev.batteryPercent),
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        FilledTonalButton(
                            onClick = { scope.launch { controller.toggleLostMode(dev.deviceId, !dev.isLostMode) } },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.WarningAmber, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (dev.isLostMode) "Disable Lost Mode" else "Enable Lost Mode (Last-Known Urgent)")
                        }
                    }
                }
            }
        }

        // Global People Tracking (Mutually Approved Pro Users Only)
        item {
            ModernSectionHeader(
                title = "Global People Tracking (Pro-to-Pro)",
                count = state.trackedPeople.size,
                subtitle = "Mutually approved Pro accounts only — instant revocation"
            )
            Spacer(Modifier.height(8.dp))
            ModernSurfaceCard {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = inviteTargetUid,
                        onValueChange = { inviteTargetUid = it },
                        label = { Text("Invite BlueLink Pro User ID") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            scope.launch {
                                val res = controller.sendProTrackingInvite(inviteTargetUid.trim())
                                if (res.isSuccess) inviteTargetUid = ""
                                Toast.makeText(
                                    context,
                                    res.exceptionOrNull()?.message ?: "Pro-to-Pro invite sent",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        enabled = state.entitlementState == GlobalTrackEntitlementState.ENTITLED_PRO && inviteTargetUid.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Send Pro Tracking Invitation")
                    }
                }
            }
        }
        items(state.pendingInvites, key = { it.inviteId }) { inv ->
            ModernSurfaceCard(borderColor = BlueLinkAmber.copy(alpha = 0.45f)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Invite from ${inv.fromDisplayName}", fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { scope.launch { controller.acceptProTrackingInvite(inv.inviteId) } },
                            modifier = Modifier.weight(1f)
                        ) { Text("Accept") }
                        OutlinedButton(
                            onClick = { scope.launch { controller.revokePersonAccess(inv.fromUid) } },
                            modifier = Modifier.weight(1f)
                        ) { Text("Decline") }
                    }
                }
            }
        }
        items(state.trackedPeople, key = { it.uid }) { person ->
            ModernSurfaceCard {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(person.displayName, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Updated ${formatGtTime(person.updatedAtMs)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        FreshnessBadge(person.freshness)
                    }
                    if (person.latitude != null && person.longitude != null) {
                        Text(
                            text = String.format(Locale.US, "%.5f, %.5f", person.latitude, person.longitude),
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    OutlinedButton(
                        onClick = { scope.launch { controller.revokePersonAccess(person.uid) } },
                        border = BorderStroke(1.dp, BlueLinkRose.copy(alpha = 0.5f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = BlueLinkRose),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Revoke Location Sharing") }
                }
            }
        }

        // Geofencing & Location Alerts
        item {
            ModernSectionHeader(
                title = "Geofencing & Location Alerts",
                count = state.geofences.size,
                subtitle = "Enter/exit zone alerts for Global Track"
            )
            Spacer(Modifier.height(8.dp))
            ModernSurfaceCard {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = geofenceLabel,
                        onValueChange = { geofenceLabel = it },
                        label = { Text("Geofence Zone Name") },
                        placeholder = { Text("e.g., Home, School, Base Camp") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    FilledTonalButton(
                        onClick = {
                            val fix = findState.localLocation?.snapshot
                            if (fix == null) {
                                Toast.makeText(context, "Acquire GPS fix in Find tab first", Toast.LENGTH_SHORT).show()
                            } else {
                                scope.launch {
                                    controller.addGeofence(
                                        label = geofenceLabel.ifBlank { "Safe Zone" },
                                        latitude = fix.latitude,
                                        longitude = fix.longitude,
                                        radiusMeters = 200f
                                    )
                                    geofenceLabel = ""
                                }
                            }
                        },
                        enabled = state.entitlementState == GlobalTrackEntitlementState.ENTITLED_PRO,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Radar, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Create 200m Geofence Here")
                    }
                }
            }
        }
        items(state.geofences, key = { it.geofenceId }) { gf ->
            ModernSurfaceCard {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.LocationOn, contentDescription = null, tint = BlueLinkCyan)
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(gf.label, fontWeight = FontWeight.Bold)
                        Text("${gf.radiusMeters.toInt()}m radius • Enter & Exit alerts", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { scope.launch { controller.removeGeofence(gf.geofenceId) } }) {
                        Icon(Icons.Default.DeleteForever, contentDescription = "Delete geofence", tint = BlueLinkRose)
                    }
                }
            }
        }
        items(state.alerts.take(10), key = { it.id }) { alert ->
            ModernSurfaceCard(borderColor = BlueLinkAmber.copy(alpha = 0.35f)) {
                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.NotificationsActive, contentDescription = null, tint = BlueLinkAmber, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(alert.title, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
                        Text(alert.detail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }

    if (showDeleteAccountDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteAccountDialog = false },
            title = { Text("Delete Global Track Cloud Data?") },
            text = {
                Text("This permanently erases your cloud profile, registered devices, shared locations, geofences, grants, and any opt-in location history from Firebase.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteAccountDialog = false
                        scope.launch {
                            val res = controller.deleteAllCloudAccountAndLocationData()
                            Toast.makeText(
                                context,
                                res.exceptionOrNull()?.message ?: "Cloud account & location data deleted",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = BlueLinkRose, contentColor = Color.White)
                ) { Text("Delete All") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteAccountDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun FreshnessBadge(freshness: LocationFreshness) {
    val color = when (freshness) {
        LocationFreshness.LIVE -> BlueLinkEmerald
        LocationFreshness.LAST_KNOWN -> BlueLinkAmber
        LocationFreshness.STALE -> BlueLinkRose
        LocationFreshness.OFFLINE -> Color(0xFF94A3B8)
    }
    Surface(
        shape = CircleShape,
        color = color.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.4f))
    ) {
        Text(
            text = freshness.label.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = color,
            fontWeight = FontWeight.Bold,
            fontSize = 10.sp,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

private fun formatGtTime(ts: Long): String {
    if (ts <= 0L) return "Unknown"
    return DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, Locale.getDefault())
        .format(Date(ts))
}
