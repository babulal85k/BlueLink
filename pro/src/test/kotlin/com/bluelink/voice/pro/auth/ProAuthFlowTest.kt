package com.bluelink.voice.pro.auth

import com.bluelink.voice.pro.ProEntitlementVerifier
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProAuthFlowTest {

    private class FakeProAuthGateway(
        private var configured: Boolean = true,
        private var googleWebClientConfigured: Boolean = true,
        var serverGrantsProClaim: Boolean = true
    ) : ProAuthGateway {
        private val registeredUsers = mutableMapOf<String, Pair<String, ProAccountSession>>()
        private var persistedSession: ProAccountSession? = null
        var cloudDataDeletedCount = 0
        var resetEmailsSent = mutableListOf<String>()
        var failNextWith: String? = null

        override fun isFirebaseConfigured(): Boolean = configured
        override fun hasGoogleWebClientId(): Boolean = googleWebClientConfigured
        override fun currentSession(): ProAccountSession? = persistedSession
        override fun observeAuthState(onChanged: (ProAccountSession?) -> Unit): () -> Unit = {}

        override suspend fun signInWithEmail(email: String, password: String): Result<ProAccountSession> {
            failNextWith?.let { msg -> failNextWith = null; return Result.failure(IllegalStateException(msg)) }
            val record = registeredUsers[email.lowercase()]
                ?: return Result.failure(IllegalStateException("Invalid email or password."))
            if (record.first != password) {
                return Result.failure(IllegalStateException("Invalid email or password."))
            }
            val session = record.second.copy(
                hasServerProClaim = serverGrantsProClaim,
                proPackageId = if (serverGrantsProClaim) ProEntitlementVerifier.PRO_APPLICATION_ID else null
            )
            persistedSession = session
            return Result.success(session)
        }

        override suspend fun createAccountWithEmail(
            displayName: String,
            email: String,
            password: String
        ): Result<ProAccountSession> {
            val key = email.lowercase()
            if (registeredUsers.containsKey(key)) {
                return Result.failure(IllegalStateException("An account with this email already exists."))
            }
            val session = ProAccountSession(
                uid = "uid_${registeredUsers.size + 1}",
                email = email,
                displayName = displayName,
                providers = setOf("password"),
                emailVerified = false,
                hasServerProClaim = serverGrantsProClaim,
                proPackageId = if (serverGrantsProClaim) ProEntitlementVerifier.PRO_APPLICATION_ID else null
            )
            registeredUsers[key] = password to session
            persistedSession = session
            return Result.success(session)
        }

        override suspend fun signInWithGoogleIdToken(idToken: String): Result<ProAccountSession> {
            if (!idToken.startsWith("valid-google-token")) {
                return Result.failure(IllegalStateException("Invalid Google ID token."))
            }
            val session = ProAccountSession(
                uid = "google_uid_1",
                email = "pro.google@example.com",
                displayName = "Google Pro User",
                providers = setOf("google.com"),
                emailVerified = true,
                hasServerProClaim = serverGrantsProClaim,
                proPackageId = if (serverGrantsProClaim) ProEntitlementVerifier.PRO_APPLICATION_ID else null
            )
            persistedSession = session
            return Result.success(session)
        }

        override suspend fun sendPasswordReset(email: String): Result<Unit> {
            failNextWith?.let { msg -> failNextWith = null; return Result.failure(IllegalStateException(msg)) }
            resetEmailsSent.add(email)
            return Result.success(Unit)
        }

        override suspend fun verifyServerProEntitlement(playPurchaseToken: String?): Result<ProAccountSession> {
            val current = persistedSession ?: return Result.failure(SecurityException("Signed out"))
            val updated = current.copy(
                hasServerProClaim = serverGrantsProClaim,
                proPackageId = if (serverGrantsProClaim) ProEntitlementVerifier.PRO_APPLICATION_ID else null
            )
            persistedSession = updated
            return Result.success(updated)
        }

        override suspend fun signOut(): Result<Unit> {
            persistedSession = null
            return Result.success(Unit)
        }

        override suspend fun deleteAccountAndCloudData(): Result<Unit> {
            val current = persistedSession ?: return Result.failure(SecurityException("Not signed in"))
            cloudDataDeletedCount += 1
            current.email?.lowercase()?.let { registeredUsers.remove(it) }
            persistedSession = null
            return Result.success(Unit)
        }
    }

    @Test
    fun inputValidation_rejectsInvalidEmailWeakPasswordAndMismatchedConfirmation() {
        assertNotNull(ProAuthValidator.validateEmail(""))
        assertNotNull(ProAuthValidator.validateEmail("not-an-email"))
        assertNull(ProAuthValidator.validateEmail("alice@bluelink.app"))

        assertNotNull(ProAuthValidator.validateNewPassword("short1"))
        assertNotNull(ProAuthValidator.validateNewPassword("onlyletters"))
        assertNotNull(ProAuthValidator.validateNewPassword("12345678"))
        assertNull(ProAuthValidator.validateNewPassword("StrongPass123"))

        assertNotNull(ProAuthValidator.validateConfirmPassword("StrongPass123", "Different123"))
        assertNull(ProAuthValidator.validateConfirmPassword("StrongPass123", "StrongPass123"))

        assertNotNull(ProAuthValidator.validateDisplayName("A"))
        assertNull(ProAuthValidator.validateDisplayName("Alice"))
    }

    @Test
    fun registrationLoginSessionPersistenceAndSignOut_flowWorksEndToEnd() = runTest {
        val gateway = FakeProAuthGateway(serverGrantsProClaim = true)
        val controller = ProAuthController(gateway)

        // Initial signed-out state: Welcome/Login screen, cloud features gated
        assertEquals(ProAuthScreen.WELCOME_LOGIN, controller.uiState.value.currentScreen)
        assertFalse(controller.uiState.value.isSignedIn)
        assertFalse(controller.uiState.value.canUseCloudFeatures)

        // Create account
        val created = controller.createAccount("Alice Pro", "alice@example.com", "BlueLink2026", "BlueLink2026")
        assertTrue(created.isSuccess)
        assertEquals(ProAuthScreen.ACCOUNT_PROFILE, controller.uiState.value.currentScreen)
        assertTrue(controller.uiState.value.isSignedIn)
        assertTrue(controller.uiState.value.canUseCloudFeatures)

        // Session persists across app restart (new controller reading Firebase persisted session)
        val restartedController = ProAuthController(gateway)
        assertEquals(ProAuthScreen.ACCOUNT_PROFILE, restartedController.uiState.value.currentScreen)
        assertEquals("alice@example.com", restartedController.uiState.value.session?.email)

        // Navigate to Sign Out confirmation screen and confirm sign out
        restartedController.navigateTo(ProAuthScreen.SIGN_OUT_CONFIRM)
        assertEquals(ProAuthScreen.SIGN_OUT_CONFIRM, restartedController.uiState.value.currentScreen)
        assertTrue(restartedController.confirmSignOut().isSuccess)
        assertFalse(restartedController.uiState.value.isSignedIn)
        assertEquals(ProAuthScreen.WELCOME_LOGIN, restartedController.uiState.value.currentScreen)

        // Login with wrong password fails cleanly
        assertTrue(restartedController.signInWithEmail("alice@example.com", "WrongPass9").isFailure)
        assertNotNull(restartedController.uiState.value.errorMessage)

        // Login with valid credentials succeeds
        assertTrue(restartedController.signInWithEmail("alice@example.com", "BlueLink2026").isSuccess)
        assertEquals(ProAuthScreen.ACCOUNT_PROFILE, restartedController.uiState.value.currentScreen)
        assertTrue(restartedController.uiState.value.canUseCloudFeatures)
    }

    @Test
    fun googleSignIn_exchangesIdTokenAndVerifiesServerProEntitlement() = runTest {
        val gateway = FakeProAuthGateway(serverGrantsProClaim = true)
        val controller = ProAuthController(gateway)

        controller.navigateTo(ProAuthScreen.GOOGLE_SIGN_IN)
        assertEquals(ProAuthScreen.GOOGLE_SIGN_IN, controller.uiState.value.currentScreen)

        val res = controller.signInWithGoogleIdToken("valid-google-token-xyz")
        assertTrue(res.isSuccess)
        assertEquals(ProAuthScreen.ACCOUNT_PROFILE, controller.uiState.value.currentScreen)
        assertEquals("pro.google@example.com", controller.uiState.value.session?.email)
        assertEquals(ServerEntitlementStatus.VERIFIED_PRO, controller.uiState.value.entitlementStatus)
        assertTrue(controller.uiState.value.canUseCloudFeatures)
    }

    @Test
    fun serverEntitlementRequired_unentitledUserCannotAccessCloudFeaturesWithoutServerClaim() = runTest {
        val gateway = FakeProAuthGateway(serverGrantsProClaim = false)
        val controller = ProAuthController(gateway)

        val res = controller.createAccount("NoClaim User", "noclaim@example.com", "BlueLink2026", "BlueLink2026")
        assertTrue(res.isSuccess)
        assertTrue(controller.uiState.value.isSignedIn)
        assertEquals(ServerEntitlementStatus.NOT_ENTITLED, controller.uiState.value.entitlementStatus)
        // Must NEVER grant cloud access from a local flag when server claim is missing
        assertFalse(controller.uiState.value.canUseCloudFeatures)
    }

    @Test
    fun forgotPassword_sendsResetEmailAndShowsConfirmation() = runTest {
        val gateway = FakeProAuthGateway()
        val controller = ProAuthController(gateway)

        controller.navigateTo(ProAuthScreen.FORGOT_PASSWORD)
        assertTrue(controller.sendPasswordReset("bad-email").isFailure)

        val ok = controller.sendPasswordReset("alice@example.com")
        assertTrue(ok.isSuccess)
        assertEquals(listOf("alice@example.com"), gateway.resetEmailsSent)
        assertEquals("alice@example.com", controller.uiState.value.passwordResetSentTo)
    }

    @Test
    fun accountDeletion_erasesCloudDataAndSignsUserOutCleanly() = runTest {
        val gateway = FakeProAuthGateway(serverGrantsProClaim = true)
        val controller = ProAuthController(gateway)

        controller.createAccount("Delete Me", "delete@example.com", "BlueLink2026", "BlueLink2026")
        assertTrue(controller.uiState.value.isSignedIn)

        val deleted = controller.deleteAccountAndCloudData()
        assertTrue(deleted.isSuccess)
        assertEquals(1, gateway.cloudDataDeletedCount)
        assertFalse(controller.uiState.value.isSignedIn)
        assertTrue(controller.uiState.value.accountDeleted)
        assertEquals(ProAuthScreen.WELCOME_LOGIN, controller.uiState.value.currentScreen)
    }
}
