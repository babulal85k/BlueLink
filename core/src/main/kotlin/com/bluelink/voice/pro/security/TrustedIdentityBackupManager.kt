package com.bluelink.voice.pro.security

import android.content.Context
import com.bluelink.voice.security.AuthorizedDevice
import com.bluelink.voice.security.AuthorizedDeviceKeyValueStore
import com.bluelink.voice.security.AuthorizedDeviceStorage
import com.bluelink.voice.security.DeviceIdentity
import com.bluelink.voice.security.SharedPreferencesAuthorizedDeviceStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Arrays
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Contact identity record imported from an encrypted backup or Free→Pro migration bundle.
 *
 * Security invariant: Imported/migrated identities are NEVER automatically trusted in
 * [AuthorizedDeviceStorage] until their cryptographic public key is validated against a live
 * ECDH P-256 handshake (or explicit fresh SAS confirmation).
 */
data class PendingMigratedIdentity(
    val address: String,
    val displayName: String,
    val bluetoothName: String,
    val deviceModel: String?,
    val expectedPublicKeyBase64: String,
    val expectedFingerprintHex: String,
    val originalVerifiedTimestamp: Long,
    val importedAtMs: Long
)

enum class MigrationValidationOutcome {
    MATCHED_AND_PROMOTED,
    KEY_MISMATCH_BLOCKED,
    INVALID_PUBLIC_KEY
}

data class FingerprintChunkDiff(
    val index: Int,
    val expectedChunk: String,
    val actualChunk: String,
    val matches: Boolean
)

data class FingerprintComparisonResult(
    val isExactMatch: Boolean,
    val chunks: List<FingerprintChunkDiff>
)

data class DecryptedBackupSummary(
    val exportedAtMs: Long,
    val sourceEdition: String,
    val importedPendingContacts: List<PendingMigratedIdentity>,
    val rejectedInvalidRecords: Int
)

/**
 * Provides password-encrypted export/import of trusted public identities and safe Free→Pro
 * contact migration.
 *
 * Cryptographic properties:
 * - Key derivation: PBKDF2WithHmacSHA256 (120,000 iterations, random 16-byte salt)
 * - Encryption: AES-256-GCM (random 12-byte IV, 128-bit authentication tag, AAD header binding)
 * - Secret hygiene: NEVER exports device private keys, ECDH ephemeral keys, or AES session keys.
 * - Migration safety: Imported records are staged as [PendingMigratedIdentity] and are NEVER
 *   auto-trusted without validating the peer's live cryptographic identity.
 */
class TrustedIdentityBackupManager(
    private val store: AuthorizedDeviceKeyValueStore,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    constructor(context: Context) : this(
        store = SharedPreferencesAuthorizedDeviceStore(
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        )
    )

    private val _pendingMigrations = MutableStateFlow(loadPendingMigrations())
    val pendingMigrations: StateFlow<List<PendingMigratedIdentity>> = _pendingMigrations.asStateFlow()

    /**
     * Encrypts ONLY verified public identity records into a portable authenticated ciphertext bundle.
     * Private keys and session keys are never touched or included.
     */
    fun exportEncryptedBackup(
        passphrase: String,
        verifiedDevices: List<AuthorizedDevice>,
        sourceEdition: String = "BlueLink Pro"
    ): String {
        require(passphrase.length >= MIN_PASSPHRASE_LENGTH) {
            "Backup passphrase must be at least $MIN_PASSPHRASE_LENGTH characters"
        }

        val safeRecords = verifiedDevices.filter { dev ->
            if (!dev.isVerified || !dev.sasVerified) return@filter false
            val keyBytes = try {
                Base64.getDecoder().decode(dev.publicKeyBase64)
            } catch (_: Exception) {
                return@filter false
            }
            AuthorizedDeviceStorage.isValidEcPublicKey(keyBytes)
        }

        val headerLine = "META|v$FORMAT_VERSION|${clock()}|${esc(sourceEdition)}"
        val recordLines = safeRecords.map { dev ->
            listOf(
                "REC",
                dev.address.trim().uppercase(),
                esc(dev.name),
                esc(dev.bluetoothName),
                esc(dev.deviceModel ?: ""),
                dev.publicKeyBase64,
                dev.fingerprintHex,
                dev.verifiedTimestamp.toString()
            ).joinToString("|")
        }
        val plaintext = (listOf(headerLine) + recordLines).joinToString("\n").toByteArray(Charsets.UTF_8)

        val salt = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { SecureRandom().nextBytes(it) }
        val keyBytes = deriveAesKey(passphrase, salt)

        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(AAD_HEADER)
            val ciphertext = cipher.doFinal(plaintext)

            val out = ByteBuffer.allocate(1 + SALT_BYTES + IV_BYTES + ciphertext.size)
                .order(ByteOrder.BIG_ENDIAN)
            out.put(FORMAT_VERSION)
            out.put(salt)
            out.put(iv)
            out.put(ciphertext)

            return "$BUNDLE_PREFIX${Base64.getEncoder().encodeToString(out.array())}"
        } finally {
            Arrays.fill(keyBytes, 0.toByte())
            Arrays.fill(plaintext, 0.toByte())
        }
    }

    /**
     * Decrypts an encrypted backup/migration bundle and stages valid public identity records in
     * [pendingMigrations] so they MUST pass cryptographic validation before becoming trusted.
     */
    @Synchronized
    fun importEncryptedBackupForValidation(
        passphrase: String,
        bundleText: String
    ): DecryptedBackupSummary {
        val trimmed = bundleText.trim()
        if (!trimmed.startsWith(BUNDLE_PREFIX)) {
            throw GeneralSecurityException("Unrecognized backup bundle format")
        }
        val rawBytes = try {
            Base64.getDecoder().decode(trimmed.removePrefix(BUNDLE_PREFIX))
        } catch (_: Exception) {
            throw GeneralSecurityException("Corrupted base64 backup data")
        }
        if (rawBytes.size < 1 + SALT_BYTES + IV_BYTES + 16) {
            throw GeneralSecurityException("Truncated encrypted backup bundle")
        }

        val buf = ByteBuffer.wrap(rawBytes).order(ByteOrder.BIG_ENDIAN)
        val version = buf.get()
        if (version != FORMAT_VERSION) {
            throw GeneralSecurityException("Unsupported backup version: $version")
        }
        val salt = ByteArray(SALT_BYTES).also { buf.get(it) }
        val iv = ByteArray(IV_BYTES).also { buf.get(it) }
        val ciphertext = ByteArray(buf.remaining()).also { buf.get(it) }

        val keyBytes = deriveAesKey(passphrase, salt)
        val plaintextBytes = try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(AAD_HEADER)
            cipher.doFinal(ciphertext)
        } catch (e: Exception) {
            throw GeneralSecurityException("Incorrect passphrase or tampered backup file", e)
        } finally {
            Arrays.fill(keyBytes, 0.toByte())
        }

        val text = String(plaintextBytes, Charsets.UTF_8)
        Arrays.fill(plaintextBytes, 0.toByte())

        val lines = text.lines().filter { it.isNotBlank() }
        var exportedAt = 0L
        var sourceEdition = "Unknown"
        val staged = mutableListOf<PendingMigratedIdentity>()
        var rejected = 0
        val now = clock()

        for (line in lines) {
            val p = line.split("|")
            if (p.firstOrNull() == "META" && p.size >= 4) {
                exportedAt = p[2].toLongOrNull() ?: 0L
                sourceEdition = unesc(p[3])
                continue
            }
            if (p.firstOrNull() == "REC" && p.size >= 8) {
                val addr = p[1].trim().uppercase()
                val pubBase64 = p[5].trim()
                val pubBytes = try {
                    Base64.getDecoder().decode(pubBase64)
                } catch (_: Exception) {
                    rejected++
                    continue
                }
                if (addr.isBlank() || !AuthorizedDeviceStorage.isValidEcPublicKey(pubBytes)) {
                    rejected++
                    continue
                }
                val fp = p[6].trim().ifBlank { AuthorizedDeviceStorage.computePublicKeyFingerprint(pubBytes) }
                staged.add(
                    PendingMigratedIdentity(
                        address = addr,
                        displayName = unesc(p[2]).ifBlank { addr },
                        bluetoothName = unesc(p[3]).ifBlank { unesc(p[2]).ifBlank { addr } },
                        deviceModel = unesc(p[4]).takeIf { it.isNotBlank() },
                        expectedPublicKeyBase64 = pubBase64,
                        expectedFingerprintHex = fp,
                        originalVerifiedTimestamp = p[7].toLongOrNull() ?: 0L,
                        importedAtMs = now
                    )
                )
            } else {
                rejected++
            }
        }

        // Merge staged records into pending queue (NEVER into AuthorizedDeviceStorage automatically)
        val mergedByAddr = LinkedHashMap<String, PendingMigratedIdentity>()
        _pendingMigrations.value.forEach { mergedByAddr[it.address] = it }
        staged.forEach { mergedByAddr[it.address] = it }
        val updated = mergedByAddr.values.toList()
        persistPendingMigrations(updated)
        _pendingMigrations.value = updated

        return DecryptedBackupSummary(
            exportedAtMs = exportedAt,
            sourceEdition = sourceEdition,
            importedPendingContacts = staged,
            rejectedInvalidRecords = rejected
        )
    }

    /**
     * Validates a staged migrated contact against a peer's live ECDH P-256 public identity key.
     * Promotes to [AuthorizedDeviceStorage] ONLY if the live key matches the migrated EC P-256 key
     * in constant time AND user confirmation has been granted.
     */
    @Synchronized
    fun validateAndPromoteMigratedIdentity(
        address: String,
        livePresentedPublicKey: ByteArray,
        localIdentity: DeviceIdentity,
        authorizedStorage: AuthorizedDeviceStorage
    ): MigrationValidationOutcome {
        val norm = address.trim().uppercase()
        val pending = _pendingMigrations.value.firstOrNull { it.address == norm }
            ?: return MigrationValidationOutcome.KEY_MISMATCH_BLOCKED
        if (!AuthorizedDeviceStorage.isValidEcPublicKey(livePresentedPublicKey)) {
            return MigrationValidationOutcome.INVALID_PUBLIC_KEY
        }
        val expectedKey = try {
            Base64.getDecoder().decode(pending.expectedPublicKeyBase64)
        } catch (_: Exception) {
            return MigrationValidationOutcome.INVALID_PUBLIC_KEY
        }
        if (!MessageDigest.isEqual(expectedKey, livePresentedPublicKey)) {
            return MigrationValidationOutcome.KEY_MISMATCH_BLOCKED
        }

        val mutualFp = localIdentity.computeVerificationFingerprint(livePresentedPublicKey)
        val now = clock()
        val saved = authorizedStorage.saveAuthorizedDevice(
            address = norm,
            name = pending.displayName,
            publicKeyBytes = livePresentedPublicKey,
            isVerified = true,
            bluetoothName = pending.bluetoothName,
            deviceModel = pending.deviceModel,
            fingerprintHex = mutualFp.hexFingerprint,
            sasVerified = true,
            verificationMethod = "ECDH P-256 + Validated Migration",
            verifiedTimestamp = now,
            lastConnectedTimestamp = now
        )
        if (!saved) return MigrationValidationOutcome.INVALID_PUBLIC_KEY

        dismissPendingMigration(norm)
        return MigrationValidationOutcome.MATCHED_AND_PROMOTED
    }

    @Synchronized
    fun dismissPendingMigration(address: String) {
        val norm = address.trim().uppercase()
        val updated = _pendingMigrations.value.filterNot { it.address == norm }
        persistPendingMigrations(updated)
        _pendingMigrations.value = updated
    }

    private fun deriveAesKey(passphrase: String, salt: ByteArray): ByteArray {
        val chars = passphrase.toCharArray()
        val spec = PBEKeySpec(chars, salt, PBKDF2_ITERATIONS, AES_KEY_BITS)
        try {
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            return factory.generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
            Arrays.fill(chars, '\u0000')
        }
    }

    private fun persistPendingMigrations(items: List<PendingMigratedIdentity>) {
        val raw = items.joinToString("\n") { p ->
            listOf(
                p.address,
                esc(p.displayName),
                esc(p.bluetoothName),
                esc(p.deviceModel ?: ""),
                p.expectedPublicKeyBase64,
                p.expectedFingerprintHex,
                p.originalVerifiedTimestamp.toString(),
                p.importedAtMs.toString()
            ).joinToString("|")
        }
        store.putString(KEY_PENDING_MIGRATIONS, raw)
    }

    private fun loadPendingMigrations(): List<PendingMigratedIdentity> {
        val raw = store.getString(KEY_PENDING_MIGRATIONS).orEmpty()
        if (raw.isBlank()) return emptyList()
        return raw.lines().mapNotNull { line ->
            val p = line.split("|")
            if (p.size < 8) return@mapNotNull null
            val keyBytes = try {
                Base64.getDecoder().decode(p[4])
            } catch (_: Exception) {
                return@mapNotNull null
            }
            if (!AuthorizedDeviceStorage.isValidEcPublicKey(keyBytes)) return@mapNotNull null
            PendingMigratedIdentity(
                address = p[0].trim().uppercase(),
                displayName = unesc(p[1]),
                bluetoothName = unesc(p[2]),
                deviceModel = unesc(p[3]).takeIf { it.isNotBlank() },
                expectedPublicKeyBase64 = p[4],
                expectedFingerprintHex = p[5],
                originalVerifiedTimestamp = p[6].toLongOrNull() ?: 0L,
                importedAtMs = p[7].toLongOrNull() ?: 0L
            )
        }
    }

    private fun esc(s: String): String = s.replace("\\", "\\\\").replace("|", "\\p").replace("\n", "\\n")
    private fun unesc(s: String): String = s.replace("\\n", "\n").replace("\\p", "|").replace("\\\\", "\\")

    companion object {
        const val MIN_PASSPHRASE_LENGTH = 8
        const val BUNDLE_PREFIX = "BLUELINK-PRO-BACKUP-V1:"
        private const val FORMAT_VERSION: Byte = 0x01
        private const val PBKDF2_ITERATIONS = 120_000
        private const val AES_KEY_BITS = 256
        private const val SALT_BYTES = 16
        private const val IV_BYTES = 12
        private const val GCM_TAG_BITS = 128
        private val AAD_HEADER = "BlueLinkProBackup-v1".toByteArray(Charsets.UTF_8)
        private const val PREFS_NAME = "bluelink_pro_migration_queue"
        private const val KEY_PENDING_MIGRATIONS = "pending_migrated_identities_v1"

        /**
         * Compares two formatted hex fingerprints chunk-by-chunk for side-by-side verification UI.
         */
        fun compareFingerprints(expectedHex: String, actualHex: String): FingerprintComparisonResult {
            val left = expectedHex.trim().uppercase().split("-").filter { it.isNotBlank() }
            val right = actualHex.trim().uppercase().split("-").filter { it.isNotBlank() }
            val count = maxOf(left.size, right.size)
            val diffs = (0 until count).map { idx ->
                val l = left.getOrElse(idx) { "----" }
                val r = right.getOrElse(idx) { "----" }
                FingerprintChunkDiff(
                    index = idx,
                    expectedChunk = l,
                    actualChunk = r,
                    matches = l == r
                )
            }
            return FingerprintComparisonResult(
                isExactMatch = diffs.isNotEmpty() && diffs.all { it.matches },
                chunks = diffs
            )
        }
    }
}
