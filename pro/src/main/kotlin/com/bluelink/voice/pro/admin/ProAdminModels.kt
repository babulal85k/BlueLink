package com.bluelink.voice.pro.admin

enum class AdminAccessState {
    NOT_SIGNED_IN,
    CHECKING,
    ADMIN_AUTHORIZED,
    UNAUTHORIZED_NON_ADMIN
}

/**
 * Remote feature activation & kill-switch configuration controlled exclusively by verified
 * BlueLink Pro Admins via server-side Cloud Functions (`pro_admin_config/features`).
 */
data class ProFeatureControlConfig(
    val globalTrackEnabled: Boolean = true,
    val peopleTrackingEnabled: Boolean = true,
    val myDevicesEnabled: Boolean = true,
    val geofencingEnabled: Boolean = true,
    val locationHistoryAllowed: Boolean = true,
    val groupCommunicationEnabled: Boolean = true,
    val proFindEnabled: Boolean = true,
    val securityVaultEnabled: Boolean = true,
    val proThemesEnabled: Boolean = true,
    val wearProSyncEnabled: Boolean = true,
    val maintenanceMode: Boolean = false,
    val maintenanceBanner: String = "",
    val updatedAtMs: Long = 0L
)

data class AdminManagedUser(
    val uid: String,
    val email: String,
    val displayName: String,
    val isAnonymous: Boolean,
    val isPro: Boolean,
    val isAdmin: Boolean,
    val disabled: Boolean,
    val lastSignInTime: String
)

data class AdminAuditEntry(
    val id: String,
    val adminUid: String,
    val adminEmail: String,
    val action: String,
    val target: String,
    val detail: String,
    val timestampMs: Long
)

data class ProAdminUiState(
    val accessState: AdminAccessState = AdminAccessState.NOT_SIGNED_IN,
    val adminEmail: String? = null,
    val adminUid: String? = null,
    val liveConfig: ProFeatureControlConfig = ProFeatureControlConfig(),
    val users: List<AdminManagedUser> = emptyList(),
    val auditEntries: List<AdminAuditEntry> = emptyList(),
    val isBusy: Boolean = false,
    val statusMessage: String? = null
)
