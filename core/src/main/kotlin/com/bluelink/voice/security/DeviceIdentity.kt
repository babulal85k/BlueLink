package com.bluelink.voice.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.util.Locale
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.spec.ECGenParameterSpec

/**
 * Manages the local device's persistent cryptographic identity using Android KeyStore.
 * Generates an EC P-256 key pair and computes mutual authentication fingerprints (SAS).
 */
class DeviceIdentity private constructor(private val keyPair: KeyPair) {

    val publicKey: PublicKey get() = keyPair.public
    val privateKey: PrivateKey get() = keyPair.private
    val encodedPublicKey: ByteArray get() = publicKey.encoded

    /**
     * Computes the Short Authentication String (SAS) numeric verification code (6 digits)
     * and hexadecimal fingerprint from two mutual public keys.
     */
    fun computeVerificationFingerprint(remotePublicKeyBytes: ByteArray): VerificationFingerprint {
        val localBytes = encodedPublicKey
        val sortedKeys = if (compareByteArrays(localBytes, remotePublicKeyBytes) <= 0) {
            localBytes + remotePublicKeyBytes
        } else {
            remotePublicKeyBytes + localBytes
        }

        val digest = MessageDigest.getInstance("SHA-256").digest(sortedKeys)

        // 6-digit numeric code for fast verbal comparison
        val num = (((digest[0].toInt() and 0xFF) shl 24) or
                ((digest[1].toInt() and 0xFF) shl 16) or
                ((digest[2].toInt() and 0xFF) shl 8) or
                (digest[3].toInt() and 0xFF)) and 0x7FFFFFFF
        val numericCode = String.format(Locale.US, "%06d", num % 1000000)
        val formattedCode = "${numericCode.substring(0, 3)} ${numericCode.substring(3, 6)}"

        // 32-character Hex fingerprint formatted in 4-character chunks
        val hexString = digest.joinToString("") { "%02X".format(it) }
        val formattedHex = hexString.take(32).chunked(4).joinToString("-")

        return VerificationFingerprint(
            numericCode = formattedCode,
            hexFingerprint = formattedHex,
            rawDigest = digest
        )
    }

    companion object {
        private const val KEYSTORE_ALIAS = "bluelink_identity_key"
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"

        @Volatile
        private var instance: DeviceIdentity? = null

        fun getInstance(context: Context? = null): DeviceIdentity {
            return instance ?: synchronized(this) {
                instance ?: loadOrCreateIdentity().also { instance = it }
            }
        }

        /**
         * For unit testing environments where AndroidKeyStore is not mocked.
         */
        fun createEphemeralForTesting(): DeviceIdentity {
            val kpg = KeyPairGenerator.getInstance("EC")
            kpg.initialize(ECGenParameterSpec("secp256r1"))
            return DeviceIdentity(kpg.generateKeyPair())
        }

        private fun loadOrCreateIdentity(): DeviceIdentity {
            return try {
                val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER)
                keyStore.load(null)

                if (keyStore.containsAlias(KEYSTORE_ALIAS)) {
                    val entry = keyStore.getEntry(KEYSTORE_ALIAS, null) as? KeyStore.PrivateKeyEntry
                    if (entry != null && entry.certificate != null) {
                        return DeviceIdentity(KeyPair(entry.certificate.publicKey, entry.privateKey))
                    }
                }

                // Generate new KeyPair in AndroidKeyStore
                val kpg = KeyPairGenerator.getInstance(
                    KeyProperties.KEY_ALGORITHM_EC,
                    KEYSTORE_PROVIDER
                )
                val parameterSpec = KeyGenParameterSpec.Builder(
                    KEYSTORE_ALIAS,
                    KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY
                )
                    .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                    .setDigests(KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA512)
                    .build()

                kpg.initialize(parameterSpec)
                DeviceIdentity(kpg.generateKeyPair())
            } catch (_: Exception) {
                // Fallback to standard Java EC provider if KeyStore fails (e.g., in robolectric/desktop tests)
                val kpg = KeyPairGenerator.getInstance("EC")
                kpg.initialize(ECGenParameterSpec("secp256r1"))
                DeviceIdentity(kpg.generateKeyPair())
            }
        }

        private fun compareByteArrays(a: ByteArray, b: ByteArray): Int {
            val minLen = minOf(a.size, b.size)
            for (i in 0 until minLen) {
                val byteA = a[i].toInt() and 0xFF
                val byteB = b[i].toInt() and 0xFF
                if (byteA != byteB) return byteA - byteB
            }
            return a.size - b.size
        }
    }
}

data class VerificationFingerprint(
    val numericCode: String,
    val hexFingerprint: String,
    val rawDigest: ByteArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is VerificationFingerprint) return false
        return rawDigest.contentEquals(other.rawDigest)
    }

    override fun hashCode(): Int = rawDigest.contentHashCode()
}
