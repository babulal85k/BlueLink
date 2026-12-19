package com.bluelink.voice.security

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.GeneralSecurityException

class CryptoTest {

    @Test
    fun testKeyExchangeAndMutualSessionKeys() {
        val aliceExchange = KeyExchange(isInitiator = true)
        val bobExchange = KeyExchange(isInitiator = false)

        val aliceKeys = aliceExchange.completeKeyExchange(bobExchange.localPublicKeyBytes)
        val bobKeys = bobExchange.completeKeyExchange(aliceExchange.localPublicKeyBytes)

        // Alice Tx key must equal Bob Rx key
        assertArrayEquals(aliceKeys.txKey, bobKeys.rxKey)
        // Alice Rx key must equal Bob Tx key
        assertArrayEquals(aliceKeys.rxKey, bobKeys.txKey)
        // Session salts must match
        assertArrayEquals(aliceKeys.sessionSalt, bobKeys.sessionSalt)

        aliceKeys.close()
        bobKeys.close()
    }

    @Test
    fun testAesGcmEncryptionDecryptionWithAad() {
        val aliceExchange = KeyExchange(isInitiator = true)
        val bobExchange = KeyExchange(isInitiator = false)

        val aliceKeys = aliceExchange.completeKeyExchange(bobExchange.localPublicKeyBytes)
        val bobKeys = bobExchange.completeKeyExchange(aliceExchange.localPublicKeyBytes)

        val aliceCipher = SessionCipher(aliceKeys)
        val bobCipher = SessionCipher(bobKeys)

        val plaintext = "Hello Secure BlueLink Voice".toByteArray(Charsets.UTF_8)
        val headerAad = byteArrayOf(0x42, 0x4C, 0x01, 0x10) // Mock packet header AAD

        // Alice encrypts for Bob
        val result = aliceCipher.encrypt(plaintext, headerAad)
        assertNotNull(result)
        assertEquals(1L, result.sequenceNumber)

        // Bob decrypts from Alice
        val decrypted = bobCipher.decrypt(result.sequenceNumber, result.ciphertext, headerAad)
        assertArrayEquals(plaintext, decrypted)

        aliceCipher.close()
        bobCipher.close()
    }

    @Test
    fun testTamperedAadFailsDecryption() {
        val aliceExchange = KeyExchange(isInitiator = true)
        val bobExchange = KeyExchange(isInitiator = false)

        val aliceKeys = aliceExchange.completeKeyExchange(bobExchange.localPublicKeyBytes)
        val bobKeys = bobExchange.completeKeyExchange(aliceExchange.localPublicKeyBytes)

        val aliceCipher = SessionCipher(aliceKeys)
        val bobCipher = SessionCipher(bobKeys)

        val plaintext = "Secret audio frame".toByteArray(Charsets.UTF_8)
        val originalAad = byteArrayOf(0x42, 0x4C, 0x01, 0x30)
        val tamperedAad = byteArrayOf(0x42, 0x4C, 0x01, 0x10) // Modified type byte

        val result = aliceCipher.encrypt(plaintext, originalAad)

        // Decryption with tampered AAD must throw GeneralSecurityException
        assertThrows(GeneralSecurityException::class.java) {
            bobCipher.decrypt(result.sequenceNumber, result.ciphertext, tamperedAad)
        }

        aliceCipher.close()
        bobCipher.close()
    }

    @Test
    fun testReplayAttackRejection() {
        val window = ReplayProtectionWindow(windowSize = 64)

        // In-order packet
        assertTrue(window.checkAndMark(1L))
        assertTrue(window.checkAndMark(2L))
        assertTrue(window.checkAndMark(3L))

        // Replay of sequence 2 must be rejected
        assertFalse("Replayed sequence 2 must be rejected", window.checkAndMark(2L))

        // Replay of sequence 1 must be rejected
        assertFalse("Replayed sequence 1 must be rejected", window.checkAndMark(1L))

        // Jump ahead with jitter
        assertTrue(window.checkAndMark(10L))

        // Packets within window (diff < 64) that haven't been seen yet are accepted
        assertTrue(window.checkAndMark(5L))
        // Replay of sequence 5 is now rejected
        assertFalse(window.checkAndMark(5L))

        // Packet way too old (diff >= 64)
        assertTrue(window.checkAndMark(100L))
        assertFalse("Packet 100 - 30 = 70 (> 64) must be rejected", window.checkAndMark(30L))
    }

    @Test
    fun testMutualSasVerificationFingerprintMatches() {
        val identityAlice = DeviceIdentity.createEphemeralForTesting()
        val identityBob = DeviceIdentity.createEphemeralForTesting()

        val aliceFp = identityAlice.computeVerificationFingerprint(identityBob.encodedPublicKey)
        val bobFp = identityBob.computeVerificationFingerprint(identityAlice.encodedPublicKey)

        // Both parties must compute the exact same 6-digit SAS code
        assertEquals(aliceFp.numericCode, bobFp.numericCode)
        // Both parties must compute the exact same 32-hex fingerprint
        assertEquals(aliceFp.hexFingerprint, bobFp.hexFingerprint)
    }
}
