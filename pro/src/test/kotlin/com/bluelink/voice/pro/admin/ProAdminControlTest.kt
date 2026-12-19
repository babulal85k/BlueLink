package com.bluelink.voice.pro.admin

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProAdminControlTest {

    private class FakeAdminServerGateway(
        private var callerIsAdmin: Boolean,
        private val callerUid: String = "uid_caller",
        private val callerEmail: String = "caller@bluelink.app"
    ) : ProAdminGateway {
        var config = ProFeatureControlConfig()
        val users = mutableMapOf(
            "uid_user1" to AdminManagedUser("uid_user1", "user1@example.com", "User One", false, isPro = false, isAdmin = false, disabled = false, lastSignInTime = ""),
            "uid_admin" to AdminManagedUser("uid_admin", "owner@bluelink.app", "Owner", false, isPro = true, isAdmin = true, disabled = false, lastSignInTime = "")
        )
        val audit = mutableListOf<AdminAuditEntry>()

        override suspend fun checkAdminClaims(): Result<Pair<String, String?>> {
            return if (callerIsAdmin) {
                Result.success(callerUid to callerEmail)
            } else {
                Result.failure(SecurityException("Server bluelinkAdmin claim required"))
            }
        }

        override suspend fun fetchLiveFeatureConfig(): Result<ProFeatureControlConfig> = Result.success(config)

        override suspend fun updateFeatureConfig(config: ProFeatureControlConfig): Result<ProFeatureControlConfig> {
            if (!callerIsAdmin) return Result.failure(SecurityException("Forbidden"))
            this.config = config.copy(updatedAtMs = 1_700_999_000_000L)
            audit.add(0, AdminAuditEntry("a_${audit.size + 1}", callerUid, callerEmail, "UPDATE_FEATURE_CONFIG", "features", "maintenance=${config.maintenanceMode}", 1_700_999_000_000L))
            return Result.success(this.config)
        }

        override suspend fun setUserProEntitlement(
            targetEmail: String?,
            targetUid: String?,
            enablePro: Boolean,
            disableAccount: Boolean?
        ): Result<AdminManagedUser> {
            if (!callerIsAdmin) return Result.failure(SecurityException("Forbidden"))
            val found = users.values.firstOrNull {
                (targetUid != null && it.uid == targetUid) || (targetEmail != null && it.email == targetEmail)
            } ?: return Result.failure(NoSuchElementException("User not found"))
            val updated = found.copy(
                isPro = enablePro,
                disabled = disableAccount ?: found.disabled
            )
            users[updated.uid] = updated
            audit.add(0, AdminAuditEntry("a_${audit.size + 1}", callerUid, callerEmail, if (enablePro) "ACTIVATE_USER_PRO" else "REVOKE_USER_PRO", updated.email, "pro=$enablePro", 1_700_999_001_000L))
            return Result.success(updated)
        }

        override suspend fun listUsers(): Result<List<AdminManagedUser>> {
            if (!callerIsAdmin) return Result.failure(SecurityException("Forbidden"))
            return Result.success(users.values.toList())
        }

        override suspend fun fetchAuditLog(): Result<List<AdminAuditEntry>> {
            if (!callerIsAdmin) return Result.failure(SecurityException("Forbidden"))
            return Result.success(audit.toList())
        }
    }

    @Test
    fun nonAdminUser_isDeniedAdminAccessAndCannotToggleFeaturesOrActivateUsers() = runBlocking {
        val gw = FakeAdminServerGateway(callerIsAdmin = false)
        val ctrl = ProAdminController(gw)

        assertTrue(ctrl.verifyAdminAndLoadAll().isFailure)
        assertEquals(AdminAccessState.UNAUTHORIZED_NON_ADMIN, ctrl.uiState.value.accessState)
        assertTrue(ctrl.uiState.value.users.isEmpty())
        assertTrue(ctrl.uiState.value.auditEntries.isEmpty())

        assertTrue(ctrl.publishFeatureConfig(ProFeatureControlConfig(globalTrackEnabled = false)).isFailure)
        assertTrue(ctrl.setUserProStatus(targetEmail = "user1@example.com", enablePro = true).isFailure)
        assertTrue(gw.config.globalTrackEnabled)
        assertFalse(gw.users["uid_user1"]!!.isPro)
    }

    @Test
    fun verifiedAdmin_canPublishFeatureSwitchesActivateAndRevokeProUsersAndReadAuditTrail() = runBlocking {
        val gw = FakeAdminServerGateway(callerIsAdmin = true, callerUid = "uid_admin", callerEmail = "owner@bluelink.app")
        val ctrl = ProAdminController(gw)

        assertTrue(ctrl.verifyAdminAndLoadAll().isSuccess)
        assertEquals(AdminAccessState.ADMIN_AUTHORIZED, ctrl.uiState.value.accessState)
        assertEquals(2, ctrl.uiState.value.users.size)

        // Toggle Pro features & maintenance banner
        val newCfg = ProFeatureControlConfig(
            globalTrackEnabled = true,
            groupCommunicationEnabled = false,
            locationHistoryAllowed = false,
            maintenanceMode = true,
            maintenanceBanner = "Scheduled cloud maintenance"
        )
        assertTrue(ctrl.publishFeatureConfig(newCfg).isSuccess)
        assertFalse(ctrl.uiState.value.liveConfig.groupCommunicationEnabled)
        assertFalse(ctrl.uiState.value.liveConfig.locationHistoryAllowed)
        assertTrue(ctrl.uiState.value.liveConfig.maintenanceMode)
        assertEquals("Scheduled cloud maintenance", ctrl.uiState.value.liveConfig.maintenanceBanner)

        // Activate Pro for user1 by email
        val activated = ctrl.setUserProStatus(targetEmail = "user1@example.com", enablePro = true).getOrThrow()
        assertTrue(activated.isPro)
        assertTrue(gw.users["uid_user1"]!!.isPro)

        // Revoke Pro and suspend user1 by UID
        val revoked = ctrl.setUserProStatus(targetUid = "uid_user1", enablePro = false, disableAccount = true).getOrThrow()
        assertFalse(revoked.isPro)
        assertTrue(revoked.disabled)

        // Audit trail captured all 3 immutable admin operations
        assertEquals(3, ctrl.uiState.value.auditEntries.size)
        assertEquals("REVOKE_USER_PRO", ctrl.uiState.value.auditEntries[0].action)
        assertEquals("ACTIVATE_USER_PRO", ctrl.uiState.value.auditEntries[1].action)
        assertEquals("UPDATE_FEATURE_CONFIG", ctrl.uiState.value.auditEntries[2].action)
    }
}
