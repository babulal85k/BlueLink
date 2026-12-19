package com.bluelink.voice.pro.security

import android.content.Context
import com.bluelink.voice.security.AuthorizedDeviceKeyValueStore
import com.bluelink.voice.security.SharedPreferencesAuthorizedDeviceStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

enum class SecurityEventType(val title: String) {
    SAS_VERIFIED("6-Digit SAS Verified"),
    SAS_REJECTED("SAS Verification Rejected"),
    IDENTITY_CHANGED("Identity Key Changed Warning"),
    TRUST_REVOKED("Device Trust Revoked"),
    BACKUP_EXPORTED("Encrypted Trust Backup Exported"),
    BACKUP_IMPORTED("Encrypted Backup Imported (Pending Check)"),
    MIGRATION_VALIDATED("Migrated Identity Cryptographically Validated")
}

/**
 * Local security audit event. Never contains private keys, shared secrets, or AES session keys.
 */
data class SecurityAuditEvent(
    val id: String,
    val type: SecurityEventType,
    val peerName: String,
    val peerAddress: String,
    val fingerprintPreview: String,
    val detail: String,
    val timestampMs: Long
)

class SecurityAuditLog(
    private val store: AuthorizedDeviceKeyValueStore,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    constructor(context: Context) : this(
        store = SharedPreferencesAuthorizedDeviceStore(
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        )
    )

    private val _events = MutableStateFlow(loadEvents())
    val events: StateFlow<List<SecurityAuditEvent>> = _events.asStateFlow()

    @Synchronized
    fun record(
        type: SecurityEventType,
        peerName: String,
        peerAddress: String = "",
        fingerprintHex: String = "",
        detail: String = ""
    ): SecurityAuditEvent {
        val safePreview = fingerprintHex.trim().take(19)
        val event = SecurityAuditEvent(
            id = "sec_${UUID.randomUUID().toString().take(8)}",
            type = type,
            peerName = peerName.trim().ifBlank { peerAddress.ifBlank { "Local Vault" } },
            peerAddress = peerAddress.trim().uppercase(),
            fingerprintPreview = safePreview,
            detail = detail.trim(),
            timestampMs = clock()
        )
        val updated = (listOf(event) + _events.value).take(MAX_EVENTS)
        persistEvents(updated)
        _events.value = updated
        return event
    }

    @Synchronized
    fun clearAll() {
        store.remove(KEY_EVENTS)
        _events.value = emptyList()
    }

    private fun persistEvents(events: List<SecurityAuditEvent>) {
        val raw = events.joinToString("\n") { e ->
            listOf(
                e.id,
                e.type.name,
                esc(e.peerName),
                e.peerAddress,
                esc(e.fingerprintPreview),
                esc(e.detail),
                e.timestampMs.toString()
            ).joinToString("|")
        }
        store.putString(KEY_EVENTS, raw)
    }

    private fun loadEvents(): List<SecurityAuditEvent> {
        val raw = store.getString(KEY_EVENTS).orEmpty()
        if (raw.isBlank()) return emptyList()
        return raw.lines().mapNotNull { line ->
            val p = line.split("|")
            if (p.size < 7) return@mapNotNull null
            val type = SecurityEventType.entries.firstOrNull { it.name == p[1] } ?: return@mapNotNull null
            SecurityAuditEvent(
                id = p[0],
                type = type,
                peerName = unesc(p[2]),
                peerAddress = p[3],
                fingerprintPreview = unesc(p[4]),
                detail = unesc(p[5]),
                timestampMs = p[6].toLongOrNull() ?: 0L
            )
        }
    }

    private fun esc(s: String): String = s.replace("\\", "\\\\").replace("|", "\\p").replace("\n", "\\n")
    private fun unesc(s: String): String = s.replace("\\n", "\n").replace("\\p", "|").replace("\\\\", "\\")

    companion object {
        private const val PREFS_NAME = "bluelink_pro_security_audit"
        private const val KEY_EVENTS = "audit_events_v1"
        private const val MAX_EVENTS = 200
    }
}
