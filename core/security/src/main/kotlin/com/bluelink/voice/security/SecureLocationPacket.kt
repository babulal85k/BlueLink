package com.bluelink.voice.security

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.GeneralSecurityException

enum class LocationPacketKind(val id: Byte) {
    SHARE_REQUEST(0x01),
    SHARE_ACCEPT(0x02),
    SHARE_STOP(0x03),
    LOCATION_UPDATE(0x04),
    REQUEST_REFRESH(0x05),
    BLE_TOKEN(0x06),
    DEVICE_INFO(0x07),
    RING_ALERT(0x08),
    CHAT_TEXT(0x09),
    CHAT_MEDIA_META(0x0A),
    CHAT_MEDIA_CHUNK(0x0B),
    CHAT_MEDIA_ACK(0x0C),

    // BlueLink Pro encrypted envelopes (ignored by Free clients)
    GROUP_CONTROL(0x10),
    GROUP_CHAT(0x11),
    GROUP_VOICE(0x12),
    WEAR_PRO_SYNC(0x13);

    companion object {
        fun fromId(id: Byte): LocationPacketKind? = entries.firstOrNull { it.id == id }
    }
}

data class DecryptedLocationEnvelope(
    val kind: LocationPacketKind,
    val sessionId: Long,
    val sequenceNumber: Long,
    val payload: ByteArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DecryptedLocationEnvelope) return false
        return kind == other.kind &&
            sessionId == other.sessionId &&
            sequenceNumber == other.sequenceNumber &&
            payload.contentEquals(other.payload)
    }

    override fun hashCode(): Int {
        var result = kind.hashCode()
        result = 31 * result + sessionId.hashCode()
        result = 31 * result + sequenceNumber.hashCode()
        result = 31 * result + payload.contentHashCode()
        return result
    }
}

/**
 * Encrypts and authenticates Find location-sharing packets using the active ECDH SessionCipher.
 *
 * Wire Envelope Format (20-byte header + AES-256-GCM ciphertext + 16-byte tag):
 * [0..1]   Magic ('F', 'L' -> 0x46, 0x4C)
 * [2]      Version (0x01)
 * [3]      LocationPacketKind id
 * [4..11]  Session ID (Long)
 * [12..19] Sequence Number (Long)
 * [20..21] Ciphertext Length (Short unsigned)
 * [22..N]  AES-256-GCM Ciphertext + 16-byte Tag
 *
 * First 20 bytes [0..19] are bound as Additional Authenticated Data (AAD).
 */
object SecureLocationPacket {

    private const val MAGIC_1: Byte = 0x46 // 'F'
    private const val MAGIC_2: Byte = 0x4C // 'L'
    private const val VERSION: Byte = 0x01
    private const val HEADER_SIZE = 22
    private const val MAX_CIPHERTEXT_SIZE = 3900

    private const val KEY_BUNDLE_MAGIC_1: Byte = 0x42 // 'B'
    private const val KEY_BUNDLE_MAGIC_2: Byte = 0x4B // 'K'

    fun encryptEnvelope(
        cipher: SessionCipher,
        sessionId: Long,
        kind: LocationPacketKind,
        plaintext: ByteArray
    ): ByteArray {
        val staticAad = buildStaticAad(kind, sessionId)
        val encrypted = cipher.encrypt(plaintext, staticAad)
        require(encrypted.ciphertext.size <= MAX_CIPHERTEXT_SIZE) {
            "Encrypted location payload exceeds maximum size"
        }

        val buffer = ByteBuffer.allocate(HEADER_SIZE + encrypted.ciphertext.size)
            .order(ByteOrder.BIG_ENDIAN)
        buffer.put(MAGIC_1)
        buffer.put(MAGIC_2)
        buffer.put(VERSION)
        buffer.put(kind.id)
        buffer.putLong(sessionId)
        buffer.putLong(encrypted.sequenceNumber)
        buffer.putShort(encrypted.ciphertext.size.toShort())
        buffer.put(encrypted.ciphertext)
        return buffer.array()
    }

    fun decryptEnvelope(
        cipher: SessionCipher,
        expectedSessionId: Long,
        expectedKind: LocationPacketKind? = null,
        envelopeBytes: ByteArray
    ): DecryptedLocationEnvelope {
        if (envelopeBytes.size < HEADER_SIZE + 16) {
            throw GeneralSecurityException("Truncated encrypted location envelope")
        }

        val buffer = ByteBuffer.wrap(envelopeBytes).order(ByteOrder.BIG_ENDIAN)
        val m1 = buffer.get()
        val m2 = buffer.get()
        if (m1 != MAGIC_1 || m2 != MAGIC_2) {
            throw GeneralSecurityException("Invalid encrypted location packet magic bytes")
        }
        val version = buffer.get()
        if (version != VERSION) {
            throw GeneralSecurityException("Unsupported encrypted location packet version: $version")
        }
        val kindByte = buffer.get()
        val kind = LocationPacketKind.fromId(kindByte)
            ?: throw GeneralSecurityException("Unknown location packet kind: $kindByte")
        if (expectedKind != null && kind != expectedKind) {
            throw GeneralSecurityException("Unexpected location packet kind: $kind != $expectedKind")
        }

        val sessionId = buffer.long
        if (sessionId != expectedSessionId) {
            throw GeneralSecurityException("Location packet session ID mismatch")
        }

        val sequenceNumber = buffer.long
        val ciphertextLen = buffer.short.toInt() and 0xFFFF
        if (ciphertextLen <= 16 || buffer.remaining() != ciphertextLen) {
            throw GeneralSecurityException("Invalid ciphertext length in location envelope: $ciphertextLen")
        }

        val ciphertext = ByteArray(ciphertextLen)
        buffer.get(ciphertext)

        val staticAad = buildStaticAad(kind, sessionId)
        val plaintext = cipher.decrypt(sequenceNumber, ciphertext, staticAad)

        return DecryptedLocationEnvelope(
            kind = kind,
            sessionId = sessionId,
            sequenceNumber = sequenceNumber,
            payload = plaintext
        )
    }

    private fun buildStaticAad(kind: LocationPacketKind, sessionId: Long): ByteArray {
        val buf = ByteBuffer.allocate(12).order(ByteOrder.BIG_ENDIAN)
        buf.put(MAGIC_1)
        buf.put(MAGIC_2)
        buf.put(VERSION)
        buf.put(kind.id)
        buf.putLong(sessionId)
        return buf.array()
    }

    /**
     * Encodes ephemeral ECDH public key + long-term device identity public key
     * for AUTH_CHALLENGE / AUTH_RESPONSE frames.
     */
    fun encodeKeyBundle(ephemeralPubKey: ByteArray, identityPubKey: ByteArray): ByteArray {
        val buf = ByteBuffer.allocate(6 + ephemeralPubKey.size + identityPubKey.size)
            .order(ByteOrder.BIG_ENDIAN)
        buf.put(KEY_BUNDLE_MAGIC_1)
        buf.put(KEY_BUNDLE_MAGIC_2)
        buf.putShort(ephemeralPubKey.size.toShort())
        buf.put(ephemeralPubKey)
        buf.putShort(identityPubKey.size.toShort())
        buf.put(identityPubKey)
        return buf.array()
    }

    fun decodeKeyBundle(bytes: ByteArray): Pair<ByteArray, ByteArray>? {
        if (bytes.size < 8) return null
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        if (buf.get() != KEY_BUNDLE_MAGIC_1 || buf.get() != KEY_BUNDLE_MAGIC_2) return null
        val ephLen = buf.short.toInt() and 0xFFFF
        if (ephLen <= 0 || buf.remaining() < ephLen + 2) return null
        val ephKey = ByteArray(ephLen)
        buf.get(ephKey)
        val idLen = buf.short.toInt() and 0xFFFF
        if (idLen <= 0 || buf.remaining() != idLen) return null
        val idKey = ByteArray(idLen)
        buf.get(idKey)
        return ephKey to idKey
    }
}
