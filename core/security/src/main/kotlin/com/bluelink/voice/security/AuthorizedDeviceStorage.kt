package com.bluelink.voice.security

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.KeyFactory
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.interfaces.ECPublicKey
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

/**
 * Cryptographically verified peer identity persisted on-device.
 * Never stores private keys, shared secrets, or symmetric AES session keys.
 */
data class AuthorizedDevice(
    val address: String,
    val name: String,
    val publicKeyBase64: String,
    val isVerified: Boolean,
    val verifiedTimestamp: Long,
    val findAutoShareEnabled: Boolean = true,
    val bluetoothName: String = name,
    val deviceModel: String? = null,
    val fingerprintHex: String = "",
    val sasVerified: Boolean = isVerified,
    val verificationMethod: String = DEFAULT_VERIFICATION_METHOD,
    val lastConnectedTimestamp: Long? = null
) {
    companion object {
        const val DEFAULT_VERIFICATION_METHOD = "ECDH P-256 + 6-Digit SAS"
    }
}

/**
 * Outcome of comparing a peer's presented cryptographic public key against stored trust state.
 */
sealed interface IdentityCheckResult {
    data object NotVerified : IdentityCheckResult
    data class VerifiedMatch(val device: AuthorizedDevice) : IdentityCheckResult
    data class IdentityMismatch(
        val storedDevice: AuthorizedDevice,
        val storedFingerprintHex: String,
        val presentedFingerprintHex: String
    ) : IdentityCheckResult
}

/**
 * Key-value persistence abstraction so identity storage can be backed by Android SharedPreferences
 * in production and deterministic in-memory storage in unit tests.
 */
interface AuthorizedDeviceKeyValueStore {
    fun getString(key: String): String?
    fun putString(key: String, value: String)
    fun remove(key: String)
    fun allEntries(): Map<String, String>
}

class SharedPreferencesAuthorizedDeviceStore(
    private val prefs: SharedPreferences
) : AuthorizedDeviceKeyValueStore {
    override fun getString(key: String): String? = prefs.getString(key, null)

    override fun putString(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
    }

    override fun remove(key: String) {
        prefs.edit().remove(key).apply()
    }

    override fun allEntries(): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for ((k, v) in prefs.all) {
            if (v is String) out[k] = v
        }
        return out
    }
}

class InMemoryAuthorizedDeviceStore : AuthorizedDeviceKeyValueStore {
    private val map = ConcurrentHashMap<String, String>()
    override fun getString(key: String): String? = map[key]
    override fun putString(key: String, value: String) {
        map[key] = value
    }

    override fun remove(key: String) {
        map.remove(key)
    }

    override fun allEntries(): Map<String, String> = LinkedHashMap(map)
}

/**
 * Signs and verifies integrity tags for persisted verified-contact records so tampered or
 * corrupted trust records are detected and rejected.
 */
interface RecordIntegritySigner {
    fun sign(payload: ByteArray): String
    fun verify(payload: ByteArray, signatureBase64: String): Boolean
}

class HmacRecordSigner(secretKeyBytes: ByteArray) : RecordIntegritySigner {
    private val secretKey: SecretKey = SecretKeySpec(secretKeyBytes.copyOf(), HMAC_ALGORITHM)

    override fun sign(payload: ByteArray): String {
        val mac = Mac.getInstance(HMAC_ALGORITHM)
        mac.init(secretKey)
        return Base64.getEncoder().encodeToString(mac.doFinal(payload))
    }

    override fun verify(payload: ByteArray, signatureBase64: String): Boolean {
        val provided = try {
            Base64.getDecoder().decode(signatureBase64)
        } catch (_: Exception) {
            return false
        }
        val mac = Mac.getInstance(HMAC_ALGORITHM)
        mac.init(secretKey)
        val expected = mac.doFinal(payload)
        return MessageDigest.isEqual(expected, provided)
    }

    companion object {
        private const val HMAC_ALGORITHM = "HmacSHA256"
    }
}

internal class AndroidKeyStoreRecordSigner : RecordIntegritySigner {
    private val secretKey: SecretKey by lazy { loadOrCreateKey() }

    override fun sign(payload: ByteArray): String {
        val mac = Mac.getInstance(HMAC_ALGORITHM)
        mac.init(secretKey)
        return Base64.getEncoder().encodeToString(mac.doFinal(payload))
    }

    override fun verify(payload: ByteArray, signatureBase64: String): Boolean {
        val provided = try {
            Base64.getDecoder().decode(signatureBase64)
        } catch (_: Exception) {
            return false
        }
        return try {
            val mac = Mac.getInstance(HMAC_ALGORITHM)
            mac.init(secretKey)
            val expected = mac.doFinal(payload)
            MessageDigest.isEqual(expected, provided)
        } catch (_: Exception) {
            false
        }
    }

    private fun loadOrCreateKey(): SecretKey {
        return try {
            val ks = KeyStore.getInstance(KEYSTORE_PROVIDER)
            ks.load(null)
            val existing = ks.getKey(KEYSTORE_ALIAS, null) as? SecretKey
            if (existing != null) return existing

            val keyGenerator = KeyGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_HMAC_SHA256,
                KEYSTORE_PROVIDER
            )
            val spec = KeyGenParameterSpec.Builder(
                KEYSTORE_ALIAS,
                KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY
            ).build()
            keyGenerator.init(spec)
            keyGenerator.generateKey()
        } catch (_: Exception) {
            // Non-Android JVM fallback (e.g. unit tests)
            val fallbackBytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
            SecretKeySpec(fallbackBytes, HMAC_ALGORITHM)
        }
    }

    companion object {
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val KEYSTORE_ALIAS = "bluelink_authorized_device_hmac_v1"
        private const val HMAC_ALGORITHM = "HmacSHA256"
    }
}

/**
 * Persists cryptographically verified devices in local storage with EC P-256 public key validation
 * and HMAC-SHA256 record integrity verification.
 *
 * Bluetooth pairing/bonding alone NEVER creates or updates records here; only completed ECDH P-256
 * identity exchange + manual 6-digit SAS confirmation is accepted.
 */
class AuthorizedDeviceStorage(
    private val store: AuthorizedDeviceKeyValueStore,
    private val integritySigner: RecordIntegritySigner = AndroidKeyStoreRecordSigner(),
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    constructor(context: Context) : this(
        store = SharedPreferencesAuthorizedDeviceStore(
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        ),
        integritySigner = AndroidKeyStoreRecordSigner()
    )

    private val _authorizedDevices = MutableStateFlow<List<AuthorizedDevice>>(emptyList())
    val authorizedDevices: StateFlow<List<AuthorizedDevice>> = _authorizedDevices.asStateFlow()

    init {
        loadDevices()
    }

    @Synchronized
    fun isDeviceAuthorized(address: String): Boolean {
        val dev = getAuthorizedDevice(address)
        return dev != null && dev.isVerified && dev.sasVerified
    }

    @Synchronized
    fun isFindAutoShareEnabled(address: String): Boolean {
        val dev = getAuthorizedDevice(address) ?: return false
        return dev.isVerified && dev.sasVerified && dev.findAutoShareEnabled
    }

    /**
     * Compares a peer's cryptographically presented EC P-256 identity key against stored trust.
     * Never silently trusts a replacement key.
     */
    @Synchronized
    fun verifyPeerIdentity(
        address: String,
        presentedPublicKeyBytes: ByteArray,
        presentedFingerprintHex: String? = null
    ): IdentityCheckResult {
        if (!isValidEcPublicKey(presentedPublicKeyBytes)) {
            return IdentityCheckResult.NotVerified
        }
        val stored = getAuthorizedDevice(address) ?: return IdentityCheckResult.NotVerified
        if (!stored.isVerified || !stored.sasVerified) {
            return IdentityCheckResult.NotVerified
        }
        val storedKeyBytes = decodeBase64OrNull(stored.publicKeyBase64)
            ?: return IdentityCheckResult.NotVerified
        if (!isValidEcPublicKey(storedKeyBytes)) {
            return IdentityCheckResult.NotVerified
        }

        return if (MessageDigest.isEqual(storedKeyBytes, presentedPublicKeyBytes)) {
            IdentityCheckResult.VerifiedMatch(stored)
        } else {
            val presentedFp = presentedFingerprintHex?.takeIf { it.isNotBlank() }
                ?: computePublicKeyFingerprint(presentedPublicKeyBytes)
            IdentityCheckResult.IdentityMismatch(
                storedDevice = stored,
                storedFingerprintHex = stored.fingerprintHex.ifBlank {
                    computePublicKeyFingerprint(storedKeyBytes)
                },
                presentedFingerprintHex = presentedFp
            )
        }
    }

    @Synchronized
    fun getAuthorizedDevice(address: String): AuthorizedDevice? {
        val normalized = normalizeAddress(address)
        if (normalized.isBlank()) return null
        val raw = store.getString(recordKey(normalized))
            ?: store.getString(recordKey(address))
            ?: return null
        return parseAndValidateRecord(raw, expectedAddress = normalized)?.device
    }

    /**
     * Persists a verified contact after successful ECDH P-256 key exchange and manual 6-digit SAS
     * confirmation. Returns true only if the record passes all cryptographic and consistency checks.
     */
    @Synchronized
    fun saveAuthorizedDevice(
        address: String,
        name: String,
        publicKeyBytes: ByteArray,
        isVerified: Boolean,
        findAutoShareEnabled: Boolean = true,
        bluetoothName: String = name,
        deviceModel: String? = null,
        fingerprintHex: String? = null,
        sasVerified: Boolean = isVerified,
        verificationMethod: String = AuthorizedDevice.DEFAULT_VERIFICATION_METHOD,
        verifiedTimestamp: Long = clock(),
        lastConnectedTimestamp: Long? = verifiedTimestamp
    ): Boolean {
        val normalizedAddress = normalizeAddress(address)
        if (normalizedAddress.isBlank()) return false
        if (!isVerified || !sasVerified) return false
        if (!isValidEcPublicKey(publicKeyBytes)) return false
        if (verifiedTimestamp <= 0L) return false

        val cleanName = name.trim().ifBlank { bluetoothName.trim().ifBlank { normalizedAddress } }
        val cleanBtName = bluetoothName.trim().ifBlank { cleanName }
        val cleanModel = deviceModel?.trim()?.takeIf { it.isNotBlank() }
        val cleanFingerprint = fingerprintHex?.trim()?.takeIf { it.isNotBlank() }
            ?: computePublicKeyFingerprint(publicKeyBytes)
        val cleanMethod = verificationMethod.trim().ifBlank {
            AuthorizedDevice.DEFAULT_VERIFICATION_METHOD
        }

        val device = AuthorizedDevice(
            address = normalizedAddress,
            name = cleanName,
            publicKeyBase64 = Base64.getEncoder().encodeToString(publicKeyBytes),
            isVerified = true,
            verifiedTimestamp = verifiedTimestamp,
            findAutoShareEnabled = findAutoShareEnabled,
            bluetoothName = cleanBtName,
            deviceModel = cleanModel,
            fingerprintHex = cleanFingerprint,
            sasVerified = true,
            verificationMethod = cleanMethod,
            lastConnectedTimestamp = lastConnectedTimestamp
        )

        persistSignedRecord(device)
        loadDevices()
        return true
    }

    /**
     * Updates connection metadata (last connected time, optional Bluetooth name and model)
     * for an already verified device without altering its trusted public key or verification time.
     */
    @Synchronized
    fun recordVerifiedConnection(
        address: String,
        connectedAtMs: Long = clock(),
        bluetoothName: String? = null,
        deviceModel: String? = null
    ): Boolean {
        val existing = getAuthorizedDevice(address) ?: return false
        val updatedBtName = bluetoothName?.trim()?.takeIf { it.isNotBlank() } ?: existing.bluetoothName
        val updatedName = existing.name.ifBlank { updatedBtName }
        val updatedModel = deviceModel?.trim()?.takeIf { it.isNotBlank() } ?: existing.deviceModel
        val updated = existing.copy(
            name = updatedName,
            bluetoothName = updatedBtName,
            deviceModel = updatedModel,
            lastConnectedTimestamp = connectedAtMs
        )
        persistSignedRecord(updated)
        loadDevices()
        return true
    }

    @Synchronized
    fun updateDeviceModel(address: String, deviceModel: String?): Boolean {
        val cleanModel = deviceModel?.trim()?.takeIf { it.isNotBlank() } ?: return false
        val existing = getAuthorizedDevice(address) ?: return false
        if (existing.deviceModel == cleanModel) return true
        persistSignedRecord(existing.copy(deviceModel = cleanModel))
        loadDevices()
        return true
    }

    @Synchronized
    fun setFindAutoShareEnabled(address: String, enabled: Boolean) {
        val existing = getAuthorizedDevice(address) ?: return
        persistSignedRecord(existing.copy(findAutoShareEnabled = enabled))
        loadDevices()
    }

    @Synchronized
    fun revokeDevice(address: String) {
        val normalized = normalizeAddress(address)
        store.remove(recordKey(normalized))
        if (normalized != address) {
            store.remove(recordKey(address))
        }
        loadDevices()
    }

    private fun persistSignedRecord(device: AuthorizedDevice) {
        val canonical = canonicalPayload(device)
        val mac = integritySigner.sign(canonical.toByteArray(Charsets.UTF_8))
        val encoded = SimpleJsonObject.encode(
            linkedMapOf(
                "schemaVersion" to SCHEMA_VERSION.toString(),
                "address" to device.address,
                "name" to device.name,
                "bluetoothName" to device.bluetoothName,
                "deviceModel" to (device.deviceModel ?: ""),
                "publicKey" to device.publicKeyBase64,
                "fingerprintHex" to device.fingerprintHex,
                "isVerified" to device.isVerified.toString(),
                "sasVerified" to device.sasVerified.toString(),
                "verificationMethod" to device.verificationMethod,
                "verifiedTimestamp" to device.verifiedTimestamp.toString(),
                "lastConnectedTimestamp" to (device.lastConnectedTimestamp?.toString() ?: ""),
                "findAutoShareEnabled" to device.findAutoShareEnabled.toString(),
                "integrityMac" to mac
            )
        )
        store.putString(recordKey(device.address), encoded)
    }

    private fun loadDevices() {
        val valid = mutableListOf<AuthorizedDevice>()
        val entries = store.allEntries()
        for ((key, raw) in entries) {
            if (!key.startsWith(KEY_PREFIX)) continue
            val expectedAddress = normalizeAddress(key.removePrefix(KEY_PREFIX))
            val parsed = parseAndValidateRecord(raw, expectedAddress = expectedAddress)
            if (parsed != null) {
                valid.add(parsed.device)
                if (parsed.needsMigrationReseal) {
                    persistSignedRecord(parsed.device)
                }
            }
        }
        valid.sortByDescending { it.lastConnectedTimestamp ?: it.verifiedTimestamp }
        _authorizedDevices.value = valid
    }

    private data class ParsedRecord(
        val device: AuthorizedDevice,
        val needsMigrationReseal: Boolean
    )

    private fun parseAndValidateRecord(raw: String, expectedAddress: String?): ParsedRecord? {
        val fields = SimpleJsonObject.decode(raw) ?: return null

        val address = normalizeAddress(fields["address"] ?: return null)
        if (address.isBlank()) return null
        if (expectedAddress != null && address != expectedAddress) return null

        val name = fields["name"]?.trim().orEmpty().ifBlank { address }
        val bluetoothName = fields["bluetoothName"]?.trim().orEmpty().ifBlank { name }
        val deviceModel = fields["deviceModel"]?.trim()?.takeIf { it.isNotBlank() }
        val publicKeyBase64 = fields["publicKey"]?.trim() ?: return null
        val publicKeyBytes = decodeBase64OrNull(publicKeyBase64) ?: return null
        if (!isValidEcPublicKey(publicKeyBytes)) return null

        val isVerified = fields["isVerified"]?.toBooleanStrictOrNull() ?: return null
        val verifiedTimestamp = fields["verifiedTimestamp"]?.toLongOrNull() ?: return null
        if (!isVerified || verifiedTimestamp <= 0L) return null

        val schemaVersion = fields["schemaVersion"]?.toIntOrNull() ?: 1
        val sasVerified = fields["sasVerified"]?.toBooleanStrictOrNull() ?: (schemaVersion == 1)
        if (!sasVerified) return null

        val fingerprintHex = fields["fingerprintHex"]?.trim()?.takeIf { it.isNotBlank() }
            ?: computePublicKeyFingerprint(publicKeyBytes)
        val verificationMethod = fields["verificationMethod"]?.trim()?.takeIf { it.isNotBlank() }
            ?: AuthorizedDevice.DEFAULT_VERIFICATION_METHOD
        val lastConnectedTimestamp = fields["lastConnectedTimestamp"]
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?.toLongOrNull()
        val findAutoShareEnabled = fields["findAutoShareEnabled"]?.toBooleanStrictOrNull() ?: true

        val device = AuthorizedDevice(
            address = address,
            name = name,
            publicKeyBase64 = publicKeyBase64,
            isVerified = true,
            verifiedTimestamp = verifiedTimestamp,
            findAutoShareEnabled = findAutoShareEnabled,
            bluetoothName = bluetoothName,
            deviceModel = deviceModel,
            fingerprintHex = fingerprintHex,
            sasVerified = true,
            verificationMethod = verificationMethod,
            lastConnectedTimestamp = lastConnectedTimestamp
        )

        val storedMac = fields["integrityMac"]?.trim()
        if (schemaVersion >= SCHEMA_VERSION || !storedMac.isNullOrBlank()) {
            if (storedMac.isNullOrBlank()) return null
            val canonical = canonicalPayload(device).toByteArray(Charsets.UTF_8)
            if (!integritySigner.verify(canonical, storedMac)) {
                return null
            }
            return ParsedRecord(device = device, needsMigrationReseal = false)
        }

        // Legacy v1 record with valid EC P-256 public key -> accept and seal with HMAC integrity tag.
        return ParsedRecord(device = device, needsMigrationReseal = true)
    }

    private fun canonicalPayload(device: AuthorizedDevice): String {
        return listOf(
            "v$SCHEMA_VERSION",
            device.address,
            device.name,
            device.bluetoothName,
            device.deviceModel ?: "",
            device.publicKeyBase64,
            device.fingerprintHex,
            device.isVerified.toString(),
            device.sasVerified.toString(),
            device.verificationMethod,
            device.verifiedTimestamp.toString(),
            device.lastConnectedTimestamp?.toString() ?: "",
            device.findAutoShareEnabled.toString()
        ).joinToString("|")
    }

    private fun recordKey(address: String): String = "$KEY_PREFIX$address"

    private fun normalizeAddress(address: String): String = address.trim().uppercase()

    private fun decodeBase64OrNull(value: String): ByteArray? {
        return try {
            Base64.getDecoder().decode(value)
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        private const val PREFS_NAME = "bluelink_authorized_devices"
        private const val KEY_PREFIX = "dev_"
        private const val SCHEMA_VERSION = 2

        /**
         * Validates that [bytes] is a genuine X.509-encoded EC public key (secp256r1 / P-256).
         * Rejects MAC address bytes, empty arrays, and malformed key data.
         */
        fun isValidEcPublicKey(bytes: ByteArray): Boolean {
            if (bytes.size < 64) return false
            return try {
                val kf = KeyFactory.getInstance("EC")
                val key = kf.generatePublic(X509EncodedKeySpec(bytes))
                key is ECPublicKey
            } catch (_: Exception) {
                false
            }
        }

        /**
         * Produces a safe, readable 32-character hex fingerprint (XXXX-XXXX-...) derived via
         * SHA-256 over a public identity key. Never exposes secret key material.
         */
        fun computePublicKeyFingerprint(publicKeyBytes: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(publicKeyBytes)
            val hex = digest.joinToString("") { "%02X".format(it) }
            return hex.take(32).chunked(4).joinToString("-")
        }
    }
}

/**
 * Minimal, pure-Kotlin flat JSON object encoder/decoder with zero Android framework dependency
 * so storage serialization works identically on Android devices and JVM unit tests, while
 * remaining backward compatible with legacy org.json records.
 */
internal object SimpleJsonObject {
    fun encode(fields: Map<String, String>): String {
        val sb = StringBuilder()
        sb.append('{')
        var first = true
        for ((k, v) in fields) {
            if (!first) sb.append(',')
            first = false
            appendQuoted(sb, k)
            sb.append(':')
            appendQuoted(sb, v)
        }
        sb.append('}')
        return sb.toString()
    }

    fun decode(json: String): Map<String, String>? {
        val trimmed = json.trim()
        if (trimmed.length < 2 || trimmed.first() != '{' || trimmed.last() != '}') return null
        val result = LinkedHashMap<String, String>()
        var i = 1
        val len = trimmed.length - 1

        fun skipWs() {
            while (i < len && trimmed[i].isWhitespace()) i++
        }

        while (i < len) {
            skipWs()
            if (i >= len) break
            if (trimmed[i] != '"') return null
            val key = readJsonString(trimmed, i) ?: return null
            i = key.second
            skipWs()
            if (i >= len || trimmed[i] != ':') return null
            i++
            skipWs()
            if (i >= len) return null
            val value: String
            if (trimmed[i] == '"') {
                val strVal = readJsonString(trimmed, i) ?: return null
                value = strVal.first
                i = strVal.second
            } else {
                val start = i
                while (i < len && trimmed[i] != ',' && !trimmed[i].isWhitespace()) i++
                val token = trimmed.substring(start, i)
                value = if (token == "null") "" else token
            }
            result[key.first] = value
            skipWs()
            if (i < len) {
                if (trimmed[i] == ',') {
                    i++
                } else {
                    return null
                }
            }
        }
        return result
    }

    private fun appendQuoted(sb: StringBuilder, text: String) {
        sb.append('"')
        for (ch in text) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> {
                    if (ch.code < 0x20) {
                        sb.append(String.format("\\u%04x", ch.code))
                    } else {
                        sb.append(ch)
                    }
                }
            }
        }
        sb.append('"')
    }

    private fun readJsonString(s: String, startIdx: Int): Pair<String, Int>? {
        if (startIdx >= s.length || s[startIdx] != '"') return null
        val sb = StringBuilder()
        var i = startIdx + 1
        while (i < s.length) {
            val ch = s[i]
            if (ch == '"') {
                return sb.toString() to (i + 1)
            }
            if (ch == '\\') {
                i++
                if (i >= s.length) return null
                when (val esc = s[i]) {
                    '"' -> sb.append('"')
                    '\\' -> sb.append('\\')
                    '/' -> sb.append('/')
                    'n' -> sb.append('\n')
                    'r' -> sb.append('\r')
                    't' -> sb.append('\t')
                    'b' -> sb.append('\b')
                    'f' -> sb.append('\u000C')
                    'u' -> {
                        if (i + 4 >= s.length) return null
                        val code = s.substring(i + 1, i + 5).toIntOrNull(16) ?: return null
                        sb.append(code.toChar())
                        i += 4
                    }
                    else -> sb.append(esc)
                }
            } else {
                sb.append(ch)
            }
            i++
        }
        return null
    }
}
