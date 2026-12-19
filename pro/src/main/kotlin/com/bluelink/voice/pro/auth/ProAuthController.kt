package com.bluelink.voice.pro.auth

import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.bluelink.voice.pro.ProEntitlementVerifier
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.functions.FirebaseFunctions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.tasks.await

/**
 * Backend gateway for BlueLink Pro Firebase Authentication.
 * Production uses [FirebaseProAuthGateway]; unit tests substitute an in-memory gateway
 * to verify all authentication, entitlement, session persistence, and deletion flows.
 */
interface ProAuthGateway {
    fun isFirebaseConfigured(): Boolean
    fun hasGoogleWebClientId(): Boolean
    fun currentSession(): ProAccountSession?
    fun observeAuthState(onChanged: (ProAccountSession?) -> Unit): () -> Unit
    suspend fun signInWithEmail(email: String, password: String): Result<ProAccountSession>
    suspend fun createAccountWithEmail(
        displayName: String,
        email: String,
        password: String
    ): Result<ProAccountSession>
    suspend fun signInWithGoogleIdToken(idToken: String): Result<ProAccountSession>
    suspend fun sendPasswordReset(email: String): Result<Unit>
    suspend fun verifyServerProEntitlement(playPurchaseToken: String? = null): Result<ProAccountSession>
    suspend fun signOut(): Result<Unit>
    suspend fun deleteAccountAndCloudData(): Result<Unit>
}

class FirebaseProAuthGateway(private val context: Context) : ProAuthGateway {

    private var appCheckInstalled = false

    override fun isFirebaseConfigured(): Boolean {
        return try {
            val apps = FirebaseApp.getApps(context)
            if (apps.isNotEmpty()) {
                ensureAppCheck()
                true
            } else {
                val init = FirebaseApp.initializeApp(context)
                if (init != null) {
                    ensureAppCheck()
                    true
                } else {
                    false
                }
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun ensureAppCheck() {
        if (appCheckInstalled) return
        try {
            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                PlayIntegrityAppCheckProviderFactory.getInstance()
            )
            appCheckInstalled = true
        } catch (_: Exception) {
        }
    }

    fun resolveGoogleWebClientId(): String? {
        val resId = context.resources.getIdentifier(
            "default_web_client_id",
            "string",
            context.packageName
        )
        if (resId == 0) return null
        return runCatching { context.getString(resId).trim() }
            .getOrNull()
            ?.takeIf { it.isNotBlank() && it.endsWith(".apps.googleusercontent.com") }
    }

    override fun hasGoogleWebClientId(): Boolean = resolveGoogleWebClientId() != null

    /**
     * Launches Android Credential Manager to obtain a Google ID Token for Firebase Auth.
     * Must be invoked with an Activity context.
     */
    suspend fun requestGoogleIdToken(activityContext: Context): Result<String> {
        val webClientId = resolveGoogleWebClientId()
            ?: return Result.failure(
                IllegalStateException(
                    "Google Sign-In web client ID is missing. Re-download google-services.json from Firebase Console after enabling Google Sign-In and place it in pro/google-services.json."
                )
            )
        return try {
            val credentialManager = CredentialManager.create(activityContext)
            val googleIdOption = GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(false)
                .setServerClientId(webClientId)
                .setAutoSelectEnabled(false)
                .build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(googleIdOption)
                .build()
            val response = credentialManager.getCredential(activityContext, request)
            val credential = response.credential
            if (credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                val googleIdTokenCredential = GoogleIdTokenCredential.createFrom(credential.data)
                Result.success(googleIdTokenCredential.idToken)
            } else {
                Result.failure(IllegalStateException("Unexpected credential type returned by Google Sign-In."))
            }
        } catch (_: GetCredentialCancellationException) {
            Result.failure(IllegalStateException("Google Sign-In was cancelled."))
        } catch (_: NoCredentialException) {
            Result.failure(IllegalStateException("No Google account available on this device. Add a Google account in Android Settings or sign in with email."))
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.message ?: "Google Sign-In failed.", e))
        }
    }

    override fun currentSession(): ProAccountSession? {
        if (!isFirebaseConfigured()) return null
        val user = FirebaseAuth.getInstance().currentUser ?: return null
        return user.toSession(hasServerProClaim = false, proPackageId = null)
    }

    override fun observeAuthState(onChanged: (ProAccountSession?) -> Unit): () -> Unit {
        if (!isFirebaseConfigured()) return {}
        val auth = FirebaseAuth.getInstance()
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            val user = firebaseAuth.currentUser
            onChanged(user?.toSession(hasServerProClaim = false, proPackageId = null))
        }
        auth.addAuthStateListener(listener)
        return { auth.removeAuthStateListener(listener) }
    }

    override suspend fun signInWithEmail(email: String, password: String): Result<ProAccountSession> {
        if (!isFirebaseConfigured()) {
            return Result.failure(IllegalStateException("Firebase Auth is not configured in this build."))
        }
        return try {
            val res = FirebaseAuth.getInstance()
                .signInWithEmailAndPassword(email.trim(), password)
                .await()
            val user = res.user ?: return Result.failure(IllegalStateException("Authentication returned no user."))
            verifyServerProEntitlement()
        } catch (e: Exception) {
            Result.failure(IllegalStateException(mapFirebaseAuthError(e), e))
        }
    }

    override suspend fun createAccountWithEmail(
        displayName: String,
        email: String,
        password: String
    ): Result<ProAccountSession> {
        if (!isFirebaseConfigured()) {
            return Result.failure(IllegalStateException("Firebase Auth is not configured in this build."))
        }
        return try {
            val res = FirebaseAuth.getInstance()
                .createUserWithEmailAndPassword(email.trim(), password)
                .await()
            val user = res.user ?: return Result.failure(IllegalStateException("Account creation returned no user."))
            val profileUpdate = UserProfileChangeRequest.Builder()
                .setDisplayName(displayName.trim())
                .build()
            runCatching { user.updateProfile(profileUpdate).await() }
            runCatching { user.sendEmailVerification().await() }
            verifyServerProEntitlement()
        } catch (e: Exception) {
            Result.failure(IllegalStateException(mapFirebaseAuthError(e), e))
        }
    }

    override suspend fun signInWithGoogleIdToken(idToken: String): Result<ProAccountSession> {
        if (!isFirebaseConfigured()) {
            return Result.failure(IllegalStateException("Firebase Auth is not configured in this build."))
        }
        return try {
            val credential = GoogleAuthProvider.getCredential(idToken, null)
            val res = FirebaseAuth.getInstance().signInWithCredential(credential).await()
            if (res.user == null) {
                return Result.failure(IllegalStateException("Google Sign-In returned no Firebase user."))
            }
            verifyServerProEntitlement()
        } catch (e: Exception) {
            Result.failure(IllegalStateException(mapFirebaseAuthError(e), e))
        }
    }

    override suspend fun sendPasswordReset(email: String): Result<Unit> {
        if (!isFirebaseConfigured()) {
            return Result.failure(IllegalStateException("Firebase Auth is not configured in this build."))
        }
        return try {
            FirebaseAuth.getInstance().sendPasswordResetEmail(email.trim()).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(IllegalStateException(mapFirebaseAuthError(e), e))
        }
    }

    override suspend fun verifyServerProEntitlement(playPurchaseToken: String?): Result<ProAccountSession> {
        if (!isFirebaseConfigured()) {
            return Result.failure(IllegalStateException("Firebase Auth is not configured in this build."))
        }
        val user = FirebaseAuth.getInstance().currentUser
            ?: return Result.failure(SecurityException("No signed-in BlueLink Pro account."))
        return try {
            if (!playPurchaseToken.isNullOrBlank()) {
                val payload = hashMapOf(
                    "packageId" to ProEntitlementVerifier.PRO_APPLICATION_ID,
                    "playPurchaseToken" to playPurchaseToken
                )
                runCatching {
                    FirebaseFunctions.getInstance()
                        .getHttpsCallable("verifyProEntitlement")
                        .call(payload)
                        .await()
                }
            }
            // Always force-refresh the server-signed JWT ID token; never trust local booleans.
            val tokenResult = user.getIdToken(true).await()
            val claims = tokenResult.claims
            val hasProClaim = claims["bluelinkPro"] == true
            val proPackageId = claims["proPackageId"] as? String
            Result.success(user.toSession(hasServerProClaim = hasProClaim, proPackageId = proPackageId))
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.message ?: "Unable to verify Pro entitlement.", e))
        }
    }

    override suspend fun signOut(): Result<Unit> {
        if (!isFirebaseConfigured()) return Result.success(Unit)
        return try {
            FirebaseAuth.getInstance().signOut()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun deleteAccountAndCloudData(): Result<Unit> {
        if (!isFirebaseConfigured()) {
            return Result.failure(IllegalStateException("Firebase Auth is not configured."))
        }
        val user = FirebaseAuth.getInstance().currentUser
            ?: return Result.failure(SecurityException("No signed-in account to delete."))
        return try {
            // 1. Delete all cloud Global Track data server-side first.
            runCatching {
                FirebaseFunctions.getInstance()
                    .getHttpsCallable("deleteGlobalTrackAccountData")
                    .call(hashMapOf<String, Any>())
                    .await()
            }
            // 2. Permanently delete the Firebase Auth account.
            user.delete().await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(
                IllegalStateException(
                    e.message ?: "Account deletion failed. You may need to sign in again recently before deleting your account.",
                    e
                )
            )
        }
    }

    private fun FirebaseUser.toSession(
        hasServerProClaim: Boolean,
        proPackageId: String?
    ): ProAccountSession {
        val providerIds = providerData.mapNotNull { it.providerId }.filter { it != "firebase" }.toSet()
        val resolvedName = displayName?.takeIf { it.isNotBlank() }
            ?: email?.substringBefore("@")
            ?: "BlueLink Pro User"
        return ProAccountSession(
            uid = uid,
            email = email,
            displayName = resolvedName,
            providers = providerIds,
            emailVerified = isEmailVerified,
            hasServerProClaim = hasServerProClaim,
            proPackageId = proPackageId,
            createdAtMs = metadata?.creationTimestamp
        )
    }

    private fun mapFirebaseAuthError(error: Exception): String {
        val msg = error.message.orEmpty()
        return when {
            msg.contains("INVALID_LOGIN_CREDENTIALS", ignoreCase = true) ||
                msg.contains("wrong-password", ignoreCase = true) ||
                msg.contains("user-not-found", ignoreCase = true) ->
                "Invalid email or password. Please check your credentials and try again."
            msg.contains("email-already-in-use", ignoreCase = true) ->
                "An account with this email already exists. Try signing in or resetting your password."
            msg.contains("network", ignoreCase = true) ->
                "Network unavailable. You can continue using offline Bluetooth calling and offline maps without signing in."
            msg.contains("too-many-requests", ignoreCase = true) ->
                "Too many attempts. Please wait a moment and try again."
            else -> msg.ifBlank { "Authentication failed. Please try again." }
        }
    }
}

/**
 * Stateful controller driving all 6 BlueLink Pro authentication screens:
 * 1. Welcome / Login
 * 2. Create Account
 * 3. Forgot Password
 * 4. Google Sign-In
 * 5. Account Profile
 * 6. Sign Out
 */
class ProAuthController(
    private val gateway: ProAuthGateway
) {
    private val initialSession = gateway.currentSession()
    private val _uiState = MutableStateFlow(
        ProAuthUiState(
            currentScreen = if (initialSession != null) ProAuthScreen.ACCOUNT_PROFILE else ProAuthScreen.WELCOME_LOGIN,
            session = initialSession,
            entitlementStatus = when {
                initialSession == null -> ServerEntitlementStatus.SIGNED_OUT
                initialSession.isServerVerifiedPro -> ServerEntitlementStatus.VERIFIED_PRO
                else -> ServerEntitlementStatus.VERIFYING
            },
            isFirebaseConfigured = gateway.isFirebaseConfigured(),
            hasGoogleWebClientId = gateway.hasGoogleWebClientId()
        )
    )
    val uiState: StateFlow<ProAuthUiState> = _uiState.asStateFlow()

    fun navigateTo(screen: ProAuthScreen) {
        _uiState.update {
            it.copy(
                currentScreen = screen,
                errorMessage = null,
                infoMessage = null,
                accountDeleted = false
            )
        }
    }

    fun clearMessages() {
        _uiState.update { it.copy(errorMessage = null, infoMessage = null) }
    }

    suspend fun syncCurrentSession() {
        val existing = gateway.currentSession()
        if (existing == null) {
            _uiState.update {
                it.copy(
                    session = null,
                    entitlementStatus = ServerEntitlementStatus.SIGNED_OUT,
                    currentScreen = if (it.currentScreen == ProAuthScreen.ACCOUNT_PROFILE ||
                        it.currentScreen == ProAuthScreen.SIGN_OUT_CONFIRM
                    ) ProAuthScreen.WELCOME_LOGIN else it.currentScreen
                )
            }
            return
        }
        refreshServerEntitlement()
    }

    suspend fun signInWithEmail(email: String, password: String): Result<ProAccountSession> {
        ProAuthValidator.validateEmail(email)?.let { err ->
            _uiState.update { it.copy(errorMessage = err) }
            return Result.failure(IllegalArgumentException(err))
        }
        ProAuthValidator.validateLoginPassword(password)?.let { err ->
            _uiState.update { it.copy(errorMessage = err) }
            return Result.failure(IllegalArgumentException(err))
        }
        _uiState.update { it.copy(isLoading = true, errorMessage = null, infoMessage = null) }
        val result = gateway.signInWithEmail(email.trim(), password)
        return handleAuthResult(result, successMessage = "Signed in to BlueLink Pro.")
    }

    suspend fun createAccount(
        displayName: String,
        email: String,
        password: String,
        confirmPassword: String
    ): Result<ProAccountSession> {
        ProAuthValidator.validateDisplayName(displayName)?.let { err ->
            _uiState.update { it.copy(errorMessage = err) }
            return Result.failure(IllegalArgumentException(err))
        }
        ProAuthValidator.validateEmail(email)?.let { err ->
            _uiState.update { it.copy(errorMessage = err) }
            return Result.failure(IllegalArgumentException(err))
        }
        ProAuthValidator.validateNewPassword(password)?.let { err ->
            _uiState.update { it.copy(errorMessage = err) }
            return Result.failure(IllegalArgumentException(err))
        }
        ProAuthValidator.validateConfirmPassword(password, confirmPassword)?.let { err ->
            _uiState.update { it.copy(errorMessage = err) }
            return Result.failure(IllegalArgumentException(err))
        }

        _uiState.update { it.copy(isLoading = true, errorMessage = null, infoMessage = null) }
        val result = gateway.createAccountWithEmail(displayName.trim(), email.trim(), password)
        return handleAuthResult(
            result,
            successMessage = "Account created. Check your inbox if email verification is required."
        )
    }

    suspend fun signInWithGoogleIdToken(idToken: String): Result<ProAccountSession> {
        if (idToken.isBlank()) {
            val err = "Google ID token was empty."
            _uiState.update { it.copy(errorMessage = err) }
            return Result.failure(IllegalArgumentException(err))
        }
        _uiState.update { it.copy(isLoading = true, errorMessage = null, infoMessage = null) }
        val result = gateway.signInWithGoogleIdToken(idToken)
        return handleAuthResult(result, successMessage = "Signed in with Google.")
    }

    fun reportExternalAuthError(message: String) {
        _uiState.update { it.copy(isLoading = false, errorMessage = message) }
    }

    suspend fun sendPasswordReset(email: String): Result<Unit> {
        ProAuthValidator.validateEmail(email)?.let { err ->
            _uiState.update { it.copy(errorMessage = err) }
            return Result.failure(IllegalArgumentException(err))
        }
        _uiState.update { it.copy(isLoading = true, errorMessage = null, infoMessage = null) }
        val trimmed = email.trim()
        val result = gateway.sendPasswordReset(trimmed)
        result.fold(
            onSuccess = {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        passwordResetSentTo = trimmed,
                        infoMessage = "Password reset link sent to $trimmed."
                    )
                }
            },
            onFailure = { err ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = err.message ?: "Failed to send password reset email."
                    )
                }
            }
        )
        return result
    }

    suspend fun refreshServerEntitlement(playPurchaseToken: String? = null): Result<ProAccountSession> {
        _uiState.update {
            it.copy(
                isLoading = true,
                entitlementStatus = ServerEntitlementStatus.VERIFYING,
                errorMessage = null
            )
        }
        val result = gateway.verifyServerProEntitlement(playPurchaseToken)
        return result.fold(
            onSuccess = { verifiedSession ->
                val status = if (verifiedSession.isServerVerifiedPro) {
                    ServerEntitlementStatus.VERIFIED_PRO
                } else {
                    ServerEntitlementStatus.NOT_ENTITLED
                }
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        session = verifiedSession,
                        currentScreen = ProAuthScreen.ACCOUNT_PROFILE,
                        entitlementStatus = status,
                        infoMessage = if (status == ServerEntitlementStatus.VERIFIED_PRO) {
                            "Server Pro entitlement verified."
                        } else {
                            "Signed in. Server Pro entitlement is pending Google Play purchase verification."
                        }
                    )
                }
                Result.success(verifiedSession)
            },
            onFailure = { err ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        entitlementStatus = ServerEntitlementStatus.ERROR,
                        errorMessage = err.message ?: "Could not verify Pro entitlement."
                    )
                }
                Result.failure(err)
            }
        )
    }

    suspend fun confirmSignOut(): Result<Unit> {
        _uiState.update { it.copy(isLoading = true, errorMessage = null, infoMessage = null) }
        val result = gateway.signOut()
        result.fold(
            onSuccess = {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        session = null,
                        entitlementStatus = ServerEntitlementStatus.SIGNED_OUT,
                        currentScreen = ProAuthScreen.WELCOME_LOGIN,
                        infoMessage = "Signed out. Offline Bluetooth calling, chat, and offline maps remain available."
                    )
                }
            },
            onFailure = { err ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = err.message ?: "Sign out failed."
                    )
                }
            }
        )
        return result
    }

    suspend fun deleteAccountAndCloudData(): Result<Unit> {
        _uiState.update { it.copy(isLoading = true, errorMessage = null, infoMessage = null) }
        val result = gateway.deleteAccountAndCloudData()
        result.fold(
            onSuccess = {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        session = null,
                        entitlementStatus = ServerEntitlementStatus.SIGNED_OUT,
                        currentScreen = ProAuthScreen.WELCOME_LOGIN,
                        accountDeleted = true,
                        infoMessage = "Account and all Global Track cloud data permanently deleted."
                    )
                }
            },
            onFailure = { err ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = err.message ?: "Account deletion failed."
                    )
                }
            }
        )
        return result
    }

    private fun handleAuthResult(
        result: Result<ProAccountSession>,
        successMessage: String
    ): Result<ProAccountSession> {
        return result.fold(
            onSuccess = { session ->
                val status = if (session.isServerVerifiedPro) {
                    ServerEntitlementStatus.VERIFIED_PRO
                } else {
                    ServerEntitlementStatus.NOT_ENTITLED
                }
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        session = session,
                        entitlementStatus = status,
                        currentScreen = ProAuthScreen.ACCOUNT_PROFILE,
                        errorMessage = null,
                        infoMessage = successMessage
                    )
                }
                Result.success(session)
            },
            onFailure = { err ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = err.message ?: "Authentication failed."
                    )
                }
                Result.failure(err)
            }
        )
    }
}
