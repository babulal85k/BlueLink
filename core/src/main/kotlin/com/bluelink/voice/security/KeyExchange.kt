package com.bluelink.voice.security

import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.PublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.Arrays
import javax.crypto.KeyAgreement

/**
 * Implements ephemeral Elliptic Curve Diffie-Hellman (ECDH) key exchange over Curve secp256r1.
 * Uses HKDF-SHA-256 to derive distinct 256-bit AES-GCM transmission and reception session keys.
 */
class KeyExchange(val isInitiator: Boolean) {

    private val ephemeralKeyPair: KeyPair = generateEphemeralKeyPair()
    val localPublicKey: PublicKey get() = ephemeralKeyPair.public
    val localPublicKeyBytes: ByteArray get() = localPublicKey.encoded

    /**
     * Completes key agreement with remote peer's ephemeral public key bytes
     * and derives authenticated session keys.
     */
    fun completeKeyExchange(remotePublicKeyBytes: ByteArray): SessionKeys {
        val keyFactory = KeyFactory.getInstance("EC")
        val remotePublicKey = keyFactory.generatePublic(X509EncodedKeySpec(remotePublicKeyBytes))

        val keyAgreement = KeyAgreement.getInstance("ECDH")
        keyAgreement.init(ephemeralKeyPair.private)
        keyAgreement.doPhase(remotePublicKey, true)
        val sharedSecret = keyAgreement.generateSecret()

        // Derive 80 bytes of key material:
        // Key 1 (32 bytes): Initiator -> Responder AES-GCM Key
        // Key 2 (32 bytes): Responder -> Initiator AES-GCM Key
        // Salt (16 bytes): Session Base Salt for Nonce IV derivation
        val info = "BlueLink-v1-RFCOMM-SessionKeys".toByteArray(Charsets.UTF_8)
        val keyMaterial = HKDF.deriveKey(
            salt = null,
            ikm = sharedSecret,
            info = info,
            length = 80
        )

        // Securely erase the raw shared secret
        Arrays.fill(sharedSecret, 0.toByte())

        val key1 = keyMaterial.copyOfRange(0, 32)
        val key2 = keyMaterial.copyOfRange(32, 64)
        val sessionSalt = keyMaterial.copyOfRange(64, 80)

        // Clear intermediate keyMaterial array
        Arrays.fill(keyMaterial, 0.toByte())

        return if (isInitiator) {
            SessionKeys(txKey = key1, rxKey = key2, sessionSalt = sessionSalt)
        } else {
            SessionKeys(txKey = key2, rxKey = key1, sessionSalt = sessionSalt)
        }
    }

    companion object {
        fun generateEphemeralKeyPair(): KeyPair {
            val kpg = KeyPairGenerator.getInstance("EC")
            kpg.initialize(ECGenParameterSpec("secp256r1"))
            return kpg.generateKeyPair()
        }
    }
}

/**
 * Holder for derived symmetric session keys.
 * Implements AutoCloseable to ensure cryptographic material is zeroized upon session termination.
 */
class SessionKeys(
    val txKey: ByteArray,
    val rxKey: ByteArray,
    val sessionSalt: ByteArray
) : AutoCloseable {

    private var isDestroyed = false

    @Synchronized
    override fun close() {
        if (!isDestroyed) {
            Arrays.fill(txKey, 0.toByte())
            Arrays.fill(rxKey, 0.toByte())
            Arrays.fill(sessionSalt, 0.toByte())
            isDestroyed = true
        }
    }
}
