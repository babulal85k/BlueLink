package com.bluelink.voice.pro.auth

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bluelink.voice.ui.components.ModernIconBadge
import com.bluelink.voice.ui.components.ModernSurfaceCard
import com.bluelink.voice.ui.theme.BlueLinkAmber
import com.bluelink.voice.ui.theme.BlueLinkCyan
import com.bluelink.voice.ui.theme.BlueLinkEmerald
import com.bluelink.voice.ui.theme.BlueLinkRose
import kotlinx.coroutines.launch

/**
 * Complete 6-screen BlueLink Pro Firebase Authentication UI:
 * 1. Welcome / Login
 * 2. Create Account
 * 3. Forgot Password
 * 4. Google Sign-In
 * 5. Account Profile
 * 6. Sign Out
 *
 * Always lets users continue into offline Bluetooth calling and offline maps without signing in.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProAuthFlowScreen(
    onContinueOffline: () -> Unit,
    onOpenGlobalTrack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val gateway = remember(context) { FirebaseProAuthGateway(context.applicationContext) }
    val controller = remember(gateway) { ProAuthController(gateway) }
    val state by controller.uiState.collectAsStateWithLifecycle()

    DisposableEffect(gateway) {
        val unsubscribe = gateway.observeAuthState {
            scope.launch { controller.syncCurrentSession() }
        }
        onDispose { unsubscribe() }
    }

    LaunchedEffect(Unit) {
        controller.syncCurrentSession()
    }

    val handleBack: () -> Unit = {
        when (state.currentScreen) {
            ProAuthScreen.WELCOME_LOGIN,
            ProAuthScreen.ACCOUNT_PROFILE -> onContinueOffline()
            ProAuthScreen.CREATE_ACCOUNT,
            ProAuthScreen.FORGOT_PASSWORD,
            ProAuthScreen.GOOGLE_SIGN_IN -> controller.navigateTo(ProAuthScreen.WELCOME_LOGIN)
            ProAuthScreen.SIGN_OUT_CONFIRM -> controller.navigateTo(ProAuthScreen.ACCOUNT_PROFILE)
        }
    }

    BackHandler(onBack = handleBack)

    var showDeleteAccountDialog by remember { mutableStateOf(false) }

    val screenTitle = when (state.currentScreen) {
        ProAuthScreen.WELCOME_LOGIN -> "BlueLink Pro Account"
        ProAuthScreen.CREATE_ACCOUNT -> "Create Pro Account"
        ProAuthScreen.FORGOT_PASSWORD -> "Reset Password"
        ProAuthScreen.GOOGLE_SIGN_IN -> "Google Sign-In"
        ProAuthScreen.ACCOUNT_PROFILE -> "Account Profile"
        ProAuthScreen.SIGN_OUT_CONFIRM -> "Sign Out"
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = handleBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(screenTitle, fontWeight = FontWeight.Bold)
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
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                },
                actions = {
                    TextButton(onClick = onContinueOffline) {
                        Text("Offline Mode", fontWeight = FontWeight.SemiBold)
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            state.errorMessage?.let { error ->
                item {
                    StatusMessageBanner(
                        message = error,
                        accent = BlueLinkRose,
                        icon = Icons.Default.WarningAmber
                    )
                }
            }
            state.infoMessage?.let { info ->
                item {
                    StatusMessageBanner(
                        message = info,
                        accent = BlueLinkEmerald,
                        icon = Icons.Default.CheckCircle
                    )
                }
            }

            when (state.currentScreen) {
                ProAuthScreen.WELCOME_LOGIN -> {
                    item {
                        WelcomeLoginContent(
                            isLoading = state.isLoading,
                            onLogin = { email, pass ->
                                scope.launch { controller.signInWithEmail(email, pass) }
                            },
                            onOpenGoogleSignIn = { controller.navigateTo(ProAuthScreen.GOOGLE_SIGN_IN) },
                            onOpenCreateAccount = { controller.navigateTo(ProAuthScreen.CREATE_ACCOUNT) },
                            onOpenForgotPassword = { controller.navigateTo(ProAuthScreen.FORGOT_PASSWORD) },
                            onContinueOffline = onContinueOffline
                        )
                    }
                }

                ProAuthScreen.CREATE_ACCOUNT -> {
                    item {
                        CreateAccountContent(
                            isLoading = state.isLoading,
                            onCreateAccount = { name, email, pass, confirm ->
                                scope.launch { controller.createAccount(name, email, pass, confirm) }
                            },
                            onBackToLogin = { controller.navigateTo(ProAuthScreen.WELCOME_LOGIN) },
                            onContinueOffline = onContinueOffline
                        )
                    }
                }

                ProAuthScreen.FORGOT_PASSWORD -> {
                    item {
                        ForgotPasswordContent(
                            isLoading = state.isLoading,
                            sentToEmail = state.passwordResetSentTo,
                            onSendReset = { email ->
                                scope.launch { controller.sendPasswordReset(email) }
                            },
                            onBackToLogin = { controller.navigateTo(ProAuthScreen.WELCOME_LOGIN) }
                        )
                    }
                }

                ProAuthScreen.GOOGLE_SIGN_IN -> {
                    item {
                        GoogleSignInContent(
                            isLoading = state.isLoading,
                            hasGoogleWebClientId = state.hasGoogleWebClientId,
                            onLaunchGoogleSignIn = {
                                scope.launch {
                                    val tokenResult = gateway.requestGoogleIdToken(context)
                                    tokenResult.fold(
                                        onSuccess = { idToken ->
                                            controller.signInWithGoogleIdToken(idToken)
                                        },
                                        onFailure = { err ->
                                            controller.reportExternalAuthError(
                                                err.message ?: "Google Sign-In failed."
                                            )
                                        }
                                    )
                                }
                            },
                            onBackToEmailLogin = { controller.navigateTo(ProAuthScreen.WELCOME_LOGIN) },
                            onContinueOffline = onContinueOffline
                        )
                    }
                }

                ProAuthScreen.ACCOUNT_PROFILE -> {
                    item {
                        AccountProfileContent(
                            state = state,
                            onRefreshEntitlement = {
                                scope.launch { controller.refreshServerEntitlement() }
                            },
                            onOpenGlobalTrack = onOpenGlobalTrack,
                            onRequestSignOut = { controller.navigateTo(ProAuthScreen.SIGN_OUT_CONFIRM) },
                            onRequestDeleteAccount = { showDeleteAccountDialog = true },
                            onContinueOffline = onContinueOffline
                        )
                    }
                }

                ProAuthScreen.SIGN_OUT_CONFIRM -> {
                    item {
                        SignOutConfirmContent(
                            email = state.session?.email ?: state.session?.displayName ?: "Pro User",
                            isLoading = state.isLoading,
                            onConfirmSignOut = {
                                scope.launch { controller.confirmSignOut() }
                            },
                            onCancel = { controller.navigateTo(ProAuthScreen.ACCOUNT_PROFILE) }
                        )
                    }
                }
            }

            item {
                PrivacyDisclosureCard()
            }
        }
    }

    if (showDeleteAccountDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteAccountDialog = false },
            icon = { Icon(Icons.Default.DeleteForever, contentDescription = null, tint = BlueLinkRose) },
            title = { Text("Delete Account & Cloud Data?", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "${ProAuthPrivacyDisclosure.DELETION_NOTICE}\n\n" +
                        "This action cannot be undone. Offline Bluetooth calling and local verified contacts will remain available without an account."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteAccountDialog = false
                        scope.launch { controller.deleteAccountAndCloudData() }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = BlueLinkRose)
                ) {
                    Text("Delete Permanently")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteAccountDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun WelcomeLoginContent(
    isLoading: Boolean,
    onLogin: (String, String) -> Unit,
    onOpenGoogleSignIn: () -> Unit,
    onOpenCreateAccount: () -> Unit,
    onOpenForgotPassword: () -> Unit,
    onContinueOffline: () -> Unit
) {
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var passwordVisible by rememberSaveable { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ModernSurfaceCard(borderColor = BlueLinkCyan.copy(alpha = 0.4f)) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ModernIconBadge(icon = Icons.Default.Public, tint = BlueLinkCyan)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "Welcome to BlueLink Pro",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Sign in for Global Track, cloud sync & My Devices",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("Email address") },
                    leadingIcon = { Icon(Icons.Default.Email, contentDescription = null) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    singleLine = true,
                    enabled = !isLoading,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password") },
                    leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                    trailingIcon = {
                        IconButton(onClick = { passwordVisible = !passwordVisible }) {
                            Icon(
                                imageVector = if (passwordVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (passwordVisible) "Hide password" else "Show password"
                            )
                        }
                    },
                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    singleLine = true,
                    enabled = !isLoading,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onOpenForgotPassword, enabled = !isLoading) {
                        Text("Forgot password?")
                    }
                }

                Button(
                    onClick = { onLogin(email, password) },
                    enabled = !isLoading,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(Modifier.width(8.dp))
                    } else {
                        Icon(Icons.AutoMirrored.Filled.Login, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                    }
                    Text("Sign In with Email")
                }

                FilledTonalButton(
                    onClick = onOpenGoogleSignIn,
                    enabled = !isLoading,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.AccountCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Continue with Google")
                }

                OutlinedButton(
                    onClick = onOpenCreateAccount,
                    enabled = !isLoading,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Create New Pro Account")
                }
            }
        }

        // Offline bypass card — never block Bluetooth calling or offline maps
        ModernSurfaceCard(borderColor = BlueLinkEmerald.copy(alpha = 0.4f)) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ModernIconBadge(icon = Icons.Default.BluetoothConnected, tint = BlueLinkEmerald, size = 38.dp, iconSize = 20.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Use Offline Without Signing In",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = ProAuthPrivacyDisclosure.OFFLINE_GUARANTEE,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                OutlinedButton(
                    onClick = onContinueOffline,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Continue Offline (Bluetooth & Offline Maps)")
                }
            }
        }
    }
}

@Composable
private fun CreateAccountContent(
    isLoading: Boolean,
    onCreateAccount: (String, String, String, String) -> Unit,
    onBackToLogin: () -> Unit,
    onContinueOffline: () -> Unit
) {
    var displayName by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var confirmPassword by rememberSaveable { mutableStateOf("") }
    var passwordVisible by rememberSaveable { mutableStateOf(false) }

    ModernSurfaceCard(borderColor = BlueLinkCyan.copy(alpha = 0.4f)) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Create your BlueLink Pro account",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Password must be at least 8 characters with letters and numbers.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            OutlinedTextField(
                value = displayName,
                onValueChange = { displayName = it },
                label = { Text("Display Name") },
                singleLine = true,
                enabled = !isLoading,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = email,
                onValueChange = { email = it },
                label = { Text("Email Address") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                singleLine = true,
                enabled = !isLoading,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("Password") },
                trailingIcon = {
                    IconButton(onClick = { passwordVisible = !passwordVisible }) {
                        Icon(
                            if (passwordVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = "Toggle password visibility"
                        )
                    }
                },
                visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                singleLine = true,
                enabled = !isLoading,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = confirmPassword,
                onValueChange = { confirmPassword = it },
                label = { Text("Confirm Password") },
                visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                singleLine = true,
                enabled = !isLoading,
                modifier = Modifier.fillMaxWidth()
            )

            Button(
                onClick = { onCreateAccount(displayName, email, password, confirmPassword) },
                enabled = !isLoading,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text("Create Account")
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TextButton(onClick = onBackToLogin, enabled = !isLoading) {
                    Text("Back to Sign In")
                }
                TextButton(onClick = onContinueOffline, enabled = !isLoading) {
                    Text("Skip (Offline)")
                }
            }
        }
    }
}

@Composable
private fun ForgotPasswordContent(
    isLoading: Boolean,
    sentToEmail: String?,
    onSendReset: (String) -> Unit,
    onBackToLogin: () -> Unit
) {
    var email by rememberSaveable { mutableStateOf(sentToEmail.orEmpty()) }

    ModernSurfaceCard(borderColor = BlueLinkAmber.copy(alpha = 0.45f)) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ModernIconBadge(icon = Icons.Default.Key, tint = BlueLinkAmber)
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        text = "Reset your password",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "We will send a Firebase password reset link to your email.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            OutlinedTextField(
                value = email,
                onValueChange = { email = it },
                label = { Text("Account Email") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                singleLine = true,
                enabled = !isLoading,
                modifier = Modifier.fillMaxWidth()
            )

            Button(
                onClick = { onSendReset(email) },
                enabled = !isLoading,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text("Send Password Reset Email")
            }

            OutlinedButton(
                onClick = onBackToLogin,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Back to Sign In")
            }
        }
    }
}

@Composable
private fun GoogleSignInContent(
    isLoading: Boolean,
    hasGoogleWebClientId: Boolean,
    onLaunchGoogleSignIn: () -> Unit,
    onBackToEmailLogin: () -> Unit,
    onContinueOffline: () -> Unit
) {
    ModernSurfaceCard(borderColor = BlueLinkCyan.copy(alpha = 0.45f)) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ModernIconBadge(icon = Icons.Default.AccountCircle, tint = BlueLinkCyan)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        text = "Sign in with Google",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Uses Android Credential Manager + Firebase Auth",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (!hasGoogleWebClientId) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = BlueLinkAmber.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, BlueLinkAmber.copy(alpha = 0.4f))
                ) {
                    Text(
                        text = "Google OAuth web client ID (default_web_client_id) is not yet bundled in pro/google-services.json. Re-download google-services.json from Firebase Console after enabling Google Sign-In, or sign in with Email & Password below.",
                        style = MaterialTheme.typography.bodySmall,
                        color = BlueLinkAmber,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            Button(
                onClick = onLaunchGoogleSignIn,
                enabled = !isLoading,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text("Select Google Account")
            }

            OutlinedButton(
                onClick = onBackToEmailLogin,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Use Email & Password Instead")
            }

            TextButton(
                onClick = onContinueOffline,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Continue Offline without Signing In")
            }
        }
    }
}

@Composable
private fun AccountProfileContent(
    state: ProAuthUiState,
    onRefreshEntitlement: () -> Unit,
    onOpenGlobalTrack: () -> Unit,
    onRequestSignOut: () -> Unit,
    onRequestDeleteAccount: () -> Unit,
    onContinueOffline: () -> Unit
) {
    val session = state.session ?: return
    val entitlementColor = when (state.entitlementStatus) {
        ServerEntitlementStatus.VERIFIED_PRO -> BlueLinkEmerald
        ServerEntitlementStatus.VERIFYING -> BlueLinkCyan
        ServerEntitlementStatus.NOT_ENTITLED -> BlueLinkAmber
        ServerEntitlementStatus.ERROR -> BlueLinkRose
        ServerEntitlementStatus.SIGNED_OUT -> BlueLinkAmber
    }
    val entitlementLabel = when (state.entitlementStatus) {
        ServerEntitlementStatus.VERIFIED_PRO -> "Server-Verified BlueLink Pro"
        ServerEntitlementStatus.VERIFYING -> "Verifying Server Entitlement…"
        ServerEntitlementStatus.NOT_ENTITLED -> "Signed In • Server Pro Entitlement Pending"
        ServerEntitlementStatus.ERROR -> "Entitlement Check Failed"
        ServerEntitlementStatus.SIGNED_OUT -> "Signed Out"
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ModernSurfaceCard(borderColor = entitlementColor.copy(alpha = 0.45f)) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ModernIconBadge(
                        icon = if (state.canUseCloudFeatures) Icons.Default.VerifiedUser else Icons.Default.AccountCircle,
                        tint = entitlementColor
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = session.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = session.email ?: "No email linked",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = entitlementColor.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, entitlementColor.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = entitlementLabel,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = entitlementColor
                        )
                        Text(
                            text = "UID: ${session.uid}",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (session.providers.isNotEmpty()) {
                            Text(
                                text = "Sign-In Method: ${session.providers.joinToString(", ")}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Button(
                    onClick = onOpenGlobalTrack,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Public, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Open Global Track & Cloud Sync")
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = onRefreshEntitlement,
                        enabled = !state.isLoading,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Verify Pro", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onRequestSignOut,
                        enabled = !state.isLoading,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Sign Out", maxLines = 1)
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))

                OutlinedButton(
                    onClick = onContinueOffline,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Return to BlueLink Pro")
                }

                TextButton(
                    onClick = onRequestDeleteAccount,
                    enabled = !state.isLoading,
                    colors = ButtonDefaults.textButtonColors(contentColor = BlueLinkRose),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Delete Account & All Cloud Data")
                }
            }
        }
    }
}

@Composable
private fun SignOutConfirmContent(
    email: String,
    isLoading: Boolean,
    onConfirmSignOut: () -> Unit,
    onCancel: () -> Unit
) {
    ModernSurfaceCard(borderColor = BlueLinkAmber.copy(alpha = 0.45f)) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ModernIconBadge(icon = Icons.AutoMirrored.Filled.Logout, tint = BlueLinkAmber)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        text = "Sign out of $email?",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Global Track, cloud sync, and My Devices cloud updates will pause until you sign back in.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = BlueLinkEmerald.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, BlueLinkEmerald.copy(alpha = 0.35f))
            ) {
                Text(
                    text = ProAuthPrivacyDisclosure.OFFLINE_GUARANTEE,
                    style = MaterialTheme.typography.bodySmall,
                    color = BlueLinkEmerald,
                    modifier = Modifier.padding(12.dp)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onCancel,
                    enabled = !isLoading,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = onConfirmSignOut,
                    enabled = !isLoading,
                    colors = ButtonDefaults.buttonColors(containerColor = BlueLinkAmber),
                    modifier = Modifier.weight(1f)
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Text("Sign Out", color = Color.Black, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusMessageBanner(
    message: String,
    accent: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = accent.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = accent
            )
        }
    }
}

@Composable
private fun PrivacyDisclosureCard() {
    ModernSurfaceCard {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.PrivacyTip,
                    contentDescription = null,
                    tint = BlueLinkCyan,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Privacy & Entitlement Disclosure",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                text = "• ${ProAuthPrivacyDisclosure.OFFLINE_GUARANTEE}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "• ${ProAuthPrivacyDisclosure.CLOUD_SCOPE}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "• ${ProAuthPrivacyDisclosure.ENTITLEMENT_NOTICE}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
