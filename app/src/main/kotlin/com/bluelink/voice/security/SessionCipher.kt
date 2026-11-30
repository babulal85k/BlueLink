package com.bluelink.voice.security

import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * High-performance AES-256-GCM authenticated session cipher.
 * Ensures confidentiality, integrity, authenticity (via AAD), and anti-replay protection.
 */
class SessionCipher(
    private val sessionKeys: SessionKeys
) : AutoCloseable {

    private val txSecretKey: SecretKey = SecretKeySpec(sessionKeys.txKey, "AES")
    private val rxSecretKey: SecretKey = SecretKeySpec(sessionKeys.rxKey, "AES")
    private val replayWindow = ReplayProtectionWindow(windowSize = 64)

    private var txSequenceNumber: Long = 0L

    companion object {
        private const val CIPHER_TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_LENGTH_BITS = 128
        private const val NONCE_LENGTH_BYTES = 12
    }

    /**
     * Increments sequence counter and encrypts payload with AES-256-GCM.
     * The provided header bytes are bound as Additional Authenticated Data (AAD).
     */
    @Synchronized
    fun encrypt(
        plaintext: ByteArray,
        associatedData: ByteArray? = null
    ): EncryptionResult {
        val seq = ++txSequenceNumber
        val nonce = constructNonce(sessionKeys.sessionSalt, seq)

        val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
        val spec = GCMParameterSpec(GCM_TAG_LENGTH_BITS, nonce)
        cipher.init(Cipher.ENCRYPT_MODE, txSecretKey, spec)

        if (associatedData != null && associatedData.isNotEmpty()) {
            cipher.updateAAD(associatedData)
        }

        val ciphertext = cipher.doFinal(plaintext)
        return EncryptionResult(
            sequenceNumber = seq,
            ciphertext = ciphertext
        )
    }

    /**
     * Verifies replay window, authenticates AAD, and decrypts ciphertext with AES-256-GCM.
     */
    @Synchronized
    fun decrypt(
        sequenceNumber: Long,
        ciphertext: ByteArray,
        associatedData: ByteArray? = null
    ): ByteArray {
        if (!replayWindow.checkAndMark(sequenceNumber)) {
            throw GeneralSecurityException("Packet rejected: sequence $sequenceNumber failed anti-replay check (duplicate or out-of-order window)")
        }

        val nonce = constructNonce(sessionKeys.sessionSalt, sequenceNumber)
        val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
        val spec = GCMParameterSpec(GCM_TAG_LENGTH_BITS, nonce)
        cipher.init(Cipher.DECRYPT_MODE, rxSecretKey, spec)

        if (associatedData != null && associatedData.isNotEmpty()) {
            cipher.updateAAD(associatedData)
        }

        return cipher.doFinal(ciphertext)
    }

    /**
     * Constructs a deterministic 12-byte GCM nonce from 4-byte session salt prefix and 8-byte sequence number.
     */
    private fun constructNonce(salt: ByteArray, seq: Long): ByteArray {
        val buffer = ByteBuffer.allocate(NONCE_LENGTH_BYTES)
        buffer.put(salt[0])
        buffer.put(salt[1])
        buffer.put(salt[2])
        buffer.put(salt[3])
        buffer.putLong(seq)
        return buffer.array()
    }

    @Synchronized
    override fun close() {
        sessionKeys.close()
        replayWindow.reset()
    }
}

data class EncryptionResult(
    val sequenceNumber: Long,
    val ciphertext: ByteArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is EncryptionResult) return false
        if (sequenceNumber != other.sequenceNumber) return false
        return ciphertext.contentEquals(other.ciphertext)
    }

    override fun hashCode(): Int {
        var result = sequenceNumber.hashCode()
        result = 31 * result + ciphertext.contentHashCode()
        return result
    }
}
