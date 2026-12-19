package com.bluelink.voice.pro.admin

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.functions.FirebaseFunctions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.tasks.await

interface ProAdminGateway {
    suspend fun checkAdminClaims(): Result<Pair<String, String?>> // Pair(uid, email) if bluelinkAdmin == true
    suspend fun fetchLiveFeatureConfig(): Result<ProFeatureControlConfig>
    suspend fun updateFeatureConfig(config: ProFeatureControlConfig): Result<ProFeatureControlConfig>
    suspend fun setUserProEntitlement(
        targetEmail: String? = null,
        targetUid: String? = null,
        enablePro: Boolean,
        disableAccount: Boolean? = null
    ): Result<AdminManagedUser>
    suspend fun listUsers(): Result<List<AdminManagedUser>>
    suspend fun fetchAuditLog(): Result<List<AdminAuditEntry>>
}

class FirebaseProAdminGateway(private val context: Context) : ProAdminGateway {

    private fun isFirebaseReady(): Boolean {
        return try {
            FirebaseApp.getApps(context).isNotEmpty() || FirebaseApp.initializeApp(context) != null
        } catch (_: Exception) {
            false
        }
    }

    override suspend fun checkAdminClaims(): Result<Pair<String, String?>> {
        if (!isFirebaseReady()) {
            return Result.failure(IllegalStateException("Firebase not initialized"))
        }
        return try {
            val user = FirebaseAuth.getInstance().currentUser
                ?: return Result.failure(SecurityException("Sign in first"))
            val token = user.getIdToken(true).await()
            val isAdmin = token.claims["bluelinkAdmin"] == true
            if (!isAdmin) {
                return Result.failure(SecurityException("Account does not hold server-verified bluelinkAdmin claim"))
            }
            Result.success(user.uid to user.email)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun fetchLiveFeatureConfig(): Result<ProFeatureControlConfig> {
        if (!isFirebaseReady()) return Result.success(ProFeatureControlConfig())
        return try {
            val snap = FirebaseFirestore.getInstance()
                .collection("pro_admin_config")
                .document("features")
                .get()
                .await()
            if (!snap.exists()) {
                return Result.success(ProFeatureControlConfig())
            }
            Result.success(
                ProFeatureControlConfig(
                    globalTrackEnabled = snap.getBoolean("globalTrackEnabled") ?: true,
                    peopleTrackingEnabled = snap.getBoolean("peopleTrackingEnabled") ?: true,
                    myDevicesEnabled = snap.getBoolean("myDevicesEnabled") ?: true,
                    geofencingEnabled = snap.getBoolean("geofencingEnabled") ?: true,
                    locationHistoryAllowed = snap.getBoolean("locationHistoryAllowed") ?: true,
                    groupCommunicationEnabled = snap.getBoolean("groupCommunicationEnabled") ?: true,
                    proFindEnabled = snap.getBoolean("proFindEnabled") ?: true,
                    securityVaultEnabled = snap.getBoolean("securityVaultEnabled") ?: true,
                    proThemesEnabled = snap.getBoolean("proThemesEnabled") ?: true,
                    wearProSyncEnabled = snap.getBoolean("wearProSyncEnabled") ?: true,
                    maintenanceMode = snap.getBoolean("maintenanceMode") ?: false,
                    maintenanceBanner = snap.getString("maintenanceBanner").orEmpty(),
                    updatedAtMs = snap.getTimestamp("updatedAt")?.toDate()?.time ?: 0L
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun updateFeatureConfig(config: ProFeatureControlConfig): Result<ProFeatureControlConfig> {
        if (!isFirebaseReady()) return Result.failure(IllegalStateException("Firebase not initialized"))
        return try {
            val payload = mapOf(
                "config" to mapOf(
                    "globalTrackEnabled" to config.globalTrackEnabled,
                    "peopleTrackingEnabled" to config.peopleTrackingEnabled,
                    "myDevicesEnabled" to config.myDevicesEnabled,
                    "geofencingEnabled" to config.geofencingEnabled,
                    "locationHistoryAllowed" to config.locationHistoryAllowed,
                    "groupCommunicationEnabled" to config.groupCommunicationEnabled,
                    "proFindEnabled" to config.proFindEnabled,
                    "securityVaultEnabled" to config.securityVaultEnabled,
                    "proThemesEnabled" to config.proThemesEnabled,
                    "wearProSyncEnabled" to config.wearProSyncEnabled,
                    "maintenanceMode" to config.maintenanceMode,
                    "maintenanceBanner" to config.maintenanceBanner.trim().take(200)
                )
            )
            FirebaseFunctions.getInstance()
                .getHttpsCallable("adminUpdateFeatureConfig")
                .call(payload)
                .await()
            Result.success(config.copy(updatedAtMs = System.currentTimeMillis()))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun setUserProEntitlement(
        targetEmail: String?,
        targetUid: String?,
        enablePro: Boolean,
        disableAccount: Boolean?
    ): Result<AdminManagedUser> {
        if (!isFirebaseReady()) return Result.failure(IllegalStateException("Firebase not initialized"))
        return try {
            val data = mutableMapOf<String, Any>("enablePro" to enablePro)
            if (!targetEmail.isNullOrBlank()) data["targetEmail"] = targetEmail.trim()
            if (!targetUid.isNullOrBlank()) data["targetUid"] = targetUid.trim()
            if (disableAccount != null) data["disableAccount"] = disableAccount

            val res = FirebaseFunctions.getInstance()
                .getHttpsCallable("adminSetUserProEntitlement")
                .call(data)
                .await()
            @Suppress("UNCHECKED_CAST")
            val map = (res.data as? Map<String, Any?>).orEmpty()
            Result.success(
                AdminManagedUser(
                    uid = map["uid"] as? String ?: targetUid.orEmpty(),
                    email = map["email"] as? String ?: targetEmail.orEmpty(),
                    displayName = "",
                    isAnonymous = (map["email"] as? String).isNullOrBlank(),
                    isPro = map["isPro"] as? Boolean ?: enablePro,
                    isAdmin = map["isAdmin"] as? Boolean ?: false,
                    disabled = map["disabled"] as? Boolean ?: (disableAccount == true),
                    lastSignInTime = ""
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun listUsers(): Result<List<AdminManagedUser>> {
        if (!isFirebaseReady()) return Result.failure(IllegalStateException("Firebase not initialized"))
        return try {
            val res = FirebaseFunctions.getInstance()
                .getHttpsCallable("adminListUsers")
                .call()
                .await()
            @Suppress("UNCHECKED_CAST")
            val root = (res.data as? Map<String, Any?>).orEmpty()
            @Suppress("UNCHECKED_CAST")
            val rawList = (root["users"] as? List<Map<String, Any?>>).orEmpty()
            val users = rawList.map { u ->
                AdminManagedUser(
                    uid = u["uid"] as? String ?: "",
                    email = u["email"] as? String ?: "",
                    displayName = u["displayName"] as? String ?: "",
                    isAnonymous = u["isAnonymous"] as? Boolean ?: false,
                    isPro = u["isPro"] as? Boolean ?: false,
                    isAdmin = u["isAdmin"] as? Boolean ?: false,
                    disabled = u["disabled"] as? Boolean ?: false,
                    lastSignInTime = u["lastSignInTime"] as? String ?: ""
                )
            }
            Result.success(users)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun fetchAuditLog(): Result<List<AdminAuditEntry>> {
        if (!isFirebaseReady()) return Result.failure(IllegalStateException("Firebase not initialized"))
        return try {
            val res = FirebaseFunctions.getInstance()
                .getHttpsCallable("adminGetAuditLog")
                .call()
                .await()
            @Suppress("UNCHECKED_CAST")
            val root = (res.data as? Map<String, Any?>).orEmpty()
            @Suppress("UNCHECKED_CAST")
            val rawList = (root["entries"] as? List<Map<String, Any?>>).orEmpty()
            val entries = rawList.map { e ->
                AdminAuditEntry(
                    id = e["id"] as? String ?: "",
                    adminUid = e["adminUid"] as? String ?: "",
                    adminEmail = e["adminEmail"] as? String ?: "",
                    action = e["action"] as? String ?: "",
                    target = e["target"] as? String ?: "",
                    detail = e["detail"] as? String ?: "",
                    timestampMs = (e["timestampMs"] as? Number)?.toLong() ?: 0L
                )
            }
            Result.success(entries)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

/**
 * Coordinates server-authorized BlueLink Pro Admin controls (feature activation flags,
 * Pro user entitlement activation/revocation, account suspension, and admin audit trail).
 */
class ProAdminController(
    private val gateway: ProAdminGateway
) {
    private val _uiState = MutableStateFlow(ProAdminUiState())
    val uiState: StateFlow<ProAdminUiState> = _uiState.asStateFlow()

    suspend fun refreshFeatureConfigOnly() {
        val cfg = gateway.fetchLiveFeatureConfig().getOrNull() ?: return
        _uiState.update { it.copy(liveConfig = cfg) }
    }

    suspend fun verifyAdminAndLoadAll(): Result<Unit> {
        _uiState.update { it.copy(accessState = AdminAccessState.CHECKING, isBusy = true) }
        val claimCheck = gateway.checkAdminClaims()
        return claimCheck.fold(
            onSuccess = { (uid, email) ->
                val cfg = gateway.fetchLiveFeatureConfig().getOrDefault(_uiState.value.liveConfig)
                val users = gateway.listUsers().getOrDefault(emptyList())
                val audit = gateway.fetchAuditLog().getOrDefault(emptyList())
                _uiState.update {
                    it.copy(
                        accessState = AdminAccessState.ADMIN_AUTHORIZED,
                        adminUid = uid,
                        adminEmail = email,
                        liveConfig = cfg,
                        users = users,
                        auditEntries = audit,
                        isBusy = false,
                        statusMessage = "Admin session verified (${email ?: uid})"
                    )
                }
                Result.success(Unit)
            },
            onFailure = { err ->
                val cfg = gateway.fetchLiveFeatureConfig().getOrDefault(_uiState.value.liveConfig)
                val state = if (err.message?.contains("Sign in", ignoreCase = true) == true) {
                    AdminAccessState.NOT_SIGNED_IN
                } else {
                    AdminAccessState.UNAUTHORIZED_NON_ADMIN
                }
                _uiState.update {
                    it.copy(
                        accessState = state,
                        adminUid = null,
                        adminEmail = null,
                        liveConfig = cfg,
                        users = emptyList(),
                        auditEntries = emptyList(),
                        isBusy = false,
                        statusMessage = err.message
                    )
                }
                Result.failure(err)
            }
        )
    }

    suspend fun publishFeatureConfig(newConfig: ProFeatureControlConfig): Result<ProFeatureControlConfig> {
        if (_uiState.value.accessState != AdminAccessState.ADMIN_AUTHORIZED) {
            return Result.failure(SecurityException("Server-verified Admin role required"))
        }
        _uiState.update { it.copy(isBusy = true) }
        val res = gateway.updateFeatureConfig(newConfig)
        return res.fold(
            onSuccess = { saved ->
                val audit = gateway.fetchAuditLog().getOrDefault(_uiState.value.auditEntries)
                _uiState.update {
                    it.copy(
                        liveConfig = saved,
                        auditEntries = audit,
                        isBusy = false,
                        statusMessage = "Pro feature controls published globally"
                    )
                }
                Result.success(saved)
            },
            onFailure = { err ->
                _uiState.update { it.copy(isBusy = false, statusMessage = err.message ?: "Publish failed") }
                Result.failure(err)
            }
        )
    }

    suspend fun setUserProStatus(
        targetEmail: String? = null,
        targetUid: String? = null,
        enablePro: Boolean,
        disableAccount: Boolean? = null
    ): Result<AdminManagedUser> {
        if (_uiState.value.accessState != AdminAccessState.ADMIN_AUTHORIZED) {
            return Result.failure(SecurityException("Server-verified Admin role required"))
        }
        _uiState.update { it.copy(isBusy = true) }
        val res = gateway.setUserProEntitlement(targetEmail, targetUid, enablePro, disableAccount)
        return res.fold(
            onSuccess = { updatedUser ->
                val users = gateway.listUsers().getOrDefault(_uiState.value.users)
                val audit = gateway.fetchAuditLog().getOrDefault(_uiState.value.auditEntries)
                _uiState.update {
                    it.copy(
                        users = users,
                        auditEntries = audit,
                        isBusy = false,
                        statusMessage = "${if (enablePro) "Activated" else "Revoked"} Pro for ${updatedUser.email.ifBlank { updatedUser.uid }}"
                    )
                }
                Result.success(updatedUser)
            },
            onFailure = { err ->
                _uiState.update { it.copy(isBusy = false, statusMessage = err.message ?: "Update failed") }
                Result.failure(err)
            }
        )
    }
}
