package com.bluelink.voice.pro.auth

import com.bluelink.voice.pro.ProEntitlementVerifier

/**
 * Six-screen authentication workflow exclusive to BlueLink Pro (`com.bluelink.voice.pro`).
 * BlueLink Free (`com.bluelink.voice`) has no login screens and operates 100% offline.
 */
enum class ProAuthScreen {
    WELCOME_LOGIN,
    CREATE_ACCOUNT,
    FORGOT_PASSWORD,
    GOOGLE_SIGN_IN,
    ACCOUNT_PROFILE,
    SIGN_OUT_CONFIRM
}

/**
 * Server-verified Pro entitlement state derived exclusively from Firebase Auth ID token claims
 * minted by the backend after Google Play purchase / server verification.
 * Never derived from a client-side `isPro` SharedPreferences boolean.
 */
enum class ServerEntitlementStatus {
    SIGNED_OUT,
    VERIFYING,
    VERIFIED_PRO,
    NOT_ENTITLED,
    ERROR
}

data class ProAccountSession(
    val uid: String,
    val email: String?,
    val displayName: String,
    val providers: Set<String> = emptySet(),
    val emailVerified: Boolean = false,
    val hasServerProClaim: Boolean = false,
    val proPackageId: String? = null,
    val createdAtMs: Long? = null
) {
    val isServerVerifiedPro: Boolean
        get() = hasServerProClaim && proPackageId == ProEntitlementVerifier.PRO_APPLICATION_ID
}

data class ProAuthUiState(
    val currentScreen: ProAuthScreen = ProAuthScreen.WELCOME_LOGIN,
    val session: ProAccountSession? = null,
    val entitlementStatus: ServerEntitlementStatus = ServerEntitlementStatus.SIGNED_OUT,
    val isFirebaseConfigured: Boolean = true,
    val hasGoogleWebClientId: Boolean = false,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val infoMessage: String? = null,
    val passwordResetSentTo: String? = null,
    val accountDeleted: Boolean = false
) {
    val isSignedIn: Boolean
        get() = session != null

    /**
     * Global Track, cloud sync, and registered-device management require BOTH an active
     * Firebase Auth session AND a server-signed Pro entitlement claim.
     * Offline Bluetooth calling, chat, and offline MBTiles maps never require sign-in.
     */
    val canUseCloudFeatures: Boolean
        get() = session != null && entitlementStatus == ServerEntitlementStatus.VERIFIED_PRO
}

object ProAuthValidator {
    private val EMAIL_REGEX = Regex(
        "^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$"
    )

    fun validateEmail(email: String): String? {
        val trimmed = email.trim()
        if (trimmed.isEmpty()) return "Enter your email address."
        if (!EMAIL_REGEX.matches(trimmed)) return "Enter a valid email address."
        return null
    }

    fun validateLoginPassword(password: String): String? {
        if (password.isEmpty()) return "Enter your password."
        if (password.length < 6) return "Password must be at least 6 characters."
        return null
    }

    fun validateNewPassword(password: String): String? {
        if (password.length < 8) return "Password must be at least 8 characters."
        if (!password.any { it.isLetter() } || !password.any { it.isDigit() }) {
            return "Password must include at least one letter and one number."
        }
        return null
    }

    fun validateConfirmPassword(password: String, confirmPassword: String): String? {
        if (confirmPassword != password) return "Passwords do not match."
        return null
    }

    fun validateDisplayName(displayName: String): String? {
        val trimmed = displayName.trim()
        if (trimmed.length < 2) return "Display name must be at least 2 characters."
        if (trimmed.length > 48) return "Display name must be 48 characters or fewer."
        return null
    }
}

object ProAuthPrivacyDisclosure {
    const val OFFLINE_GUARANTEE =
        "Offline Bluetooth calling, walkie-talkie, encrypted chat, local verified contacts, and offline MBTiles maps work without signing in."
    const val CLOUD_SCOPE =
        "Signing in is only required for BlueLink Pro Global Track, cloud sync, and registered My Devices management."
    const val ENTITLEMENT_NOTICE =
        "Pro cloud access is verified server-side against your Google Play purchase entitlement and Firebase Auth claims — never via a local flag."
    const val DELETION_NOTICE =
        "Deleting your account permanently removes your Global Track devices, invites, grants, geofences, encrypted location history, and Firebase Auth profile."
}
