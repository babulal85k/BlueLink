package com.bluelink.voice.protocol

import java.nio.ByteBuffer

/**
 * Framed binary packet structure for BlueLink RFCOMM communication.
 *
 * Wire format (Total Header: 22 bytes):
 * [0..1]   Magic Bytes (0x42, 0x4C) -> 'B', 'L'
 * [2]      Protocol Version (0x01)
 * [3]      Message Type (Byte)
 * [4..11]  Session ID (Long, 8 bytes)
 * [12..19] Sequence Number (Long, 8 bytes)
 * [20..21] Payload Length (Short, 2 bytes, unsigned 0..4096)
 * [22..N]  Payload Bytes
 */
data class Packet(
    val type: MessageType,
    val sessionId: Long,
    val sequenceNumber: Long,
    val payload: ByteArray = ByteArray(0),
    val version: Byte = PROTOCOL_VERSION
) {
    init {
        require(payload.size <= MAX_PAYLOAD_SIZE) {
            "Payload size (${payload.size}) exceeds max limit ($MAX_PAYLOAD_SIZE)"
        }
    }

    /**
     * Serializes the 20-byte header used for AAD binding in AES-GCM:
     * Magic (2) + Version (1) + Type (1) + SessionId (8) + SequenceNumber (8)
     */
    fun getAadHeader(): ByteArray {
        val buffer = ByteBuffer.allocate(AAD_HEADER_SIZE)
        buffer.put(MAGIC_BYTE_1)
        buffer.put(MAGIC_BYTE_2)
        buffer.put(version)
        buffer.put(type.id)
        buffer.putLong(sessionId)
        buffer.putLong(sequenceNumber)
        return buffer.array()
    }

    companion object {
        const val MAGIC_BYTE_1: Byte = 0x42
        const val MAGIC_BYTE_2: Byte = 0x4C
        const val PROTOCOL_VERSION: Byte = 0x01

        const val HEADER_SIZE = 22
        const val AAD_HEADER_SIZE = 20
        const val MAX_PAYLOAD_SIZE = 4096
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Packet) return false

        if (type != other.type) return false
        if (sessionId != other.sessionId) return false
        if (sequenceNumber != other.sequenceNumber) return false
        if (version != other.version) return false
        if (!payload.contentEquals(other.payload)) return false

        return true
    }

    override fun hashCode(): Int {
        var result = type.hashCode()
        result = 31 * result + sessionId.hashCode()
        result = 31 * result + sequenceNumber.hashCode()
        result = 31 * result + version.hashCode()
        result = 31 * result + payload.contentHashCode()
        return result
    }
}
