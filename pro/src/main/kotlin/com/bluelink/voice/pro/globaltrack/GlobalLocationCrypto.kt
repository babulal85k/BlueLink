package com.bluelink.voice.pro.globaltrack

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class EncryptedLocationBlob(
    val ciphertextBase64: String,
    val ivBase64: String
)

/**
 * End-to-end AES-256-GCM encryption for BlueLink Pro Global Track coordinates.
 * Coordinates are encrypted on-device before being written to Firestore (`pro_shared_locations`,
 * `pro_users/{uid}/devices`, `pro_users/{uid}/location_history`) with AAD bound to owner & scope.
 */
object GlobalLocationCrypto {
    private const val AES_KEY_BYTES = 32
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private const val PAYLOAD_VERSION: Byte = 0x01

    fun generateKey(): ByteArray = ByteArray(AES_KEY_BYTES).also { SecureRandom().nextBytes(it) }

    fun encrypt(
        point: DecryptedGeoPoint,
        keyBytes: ByteArray,
        aadContext: String
    ): EncryptedLocationBlob {
        require(keyBytes.size == AES_KEY_BYTES) { "Global Track encryption requires a 256-bit AES key" }
        val speed = point.speedMps ?: Float.NaN
        val plaintext = ByteBuffer.allocate(1 + 8 + 8 + 4 + 4 + 8)
            .order(ByteOrder.BIG_ENDIAN)
            .put(PAYLOAD_VERSION)
            .putDouble(point.latitude)
            .putDouble(point.longitude)
            .putFloat(point.accuracyMeters)
            .putFloat(speed)
            .putLong(point.timestampMs)
            .array()

        val iv = ByteArray(IV_BYTES).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(aadContext.toByteArray(Charsets.UTF_8))
        val ciphertext = cipher.doFinal(plaintext)

        return EncryptedLocationBlob(
            ciphertextBase64 = Base64.getEncoder().encodeToString(ciphertext),
            ivBase64 = Base64.getEncoder().encodeToString(iv)
        )
    }

    fun decrypt(
        blob: EncryptedLocationBlob,
        keyBytes: ByteArray,
        aadContext: String
    ): DecryptedGeoPoint {
        if (keyBytes.size != AES_KEY_BYTES) {
            throw GeneralSecurityException("Invalid AES-256 key length")
        }
        val ciphertext = Base64.getDecoder().decode(blob.ciphertextBase64)
        val iv = Base64.getDecoder().decode(blob.ivBase64)
        if (iv.size != IV_BYTES || ciphertext.size < 16) {
            throw GeneralSecurityException("Malformed encrypted location blob")
        }

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(aadContext.toByteArray(Charsets.UTF_8))
        val plain = cipher.doFinal(ciphertext)

        if (plain.size < 33) throw GeneralSecurityException("Truncated location plaintext")
        val buf = ByteBuffer.wrap(plain).order(ByteOrder.BIG_ENDIAN)
        if (buf.get() != PAYLOAD_VERSION) {
            throw GeneralSecurityException("Unsupported location ciphertext version")
        }
        val lat = buf.double
        val lon = buf.double
        val acc = buf.float
        val rawSpeed = buf.float
        val ts = buf.long
        return DecryptedGeoPoint(
            latitude = lat,
            longitude = lon,
            accuracyMeters = acc,
            speedMps = if (rawSpeed.isFinite()) rawSpeed else null,
            timestampMs = ts
        )
    }
}
