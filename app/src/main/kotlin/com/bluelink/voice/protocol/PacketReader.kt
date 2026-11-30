package com.bluelink.voice.protocol

import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer

/**
 * Robust stream reader for BlueLink RFCOMM packets.
 * Includes automatic stream resynchronization on corrupted data.
 */
class PacketReader(private val inputStream: InputStream) {

    /**
     * Reads the next complete valid packet from the stream.
     * Blocks until a packet is received or throws IOException / EOFException on disconnect.
     */
    @Throws(IOException::class)
    fun readPacket(): Packet {
        // Step 1: Resynchronize on magic bytes
        synchronizeToMagic()

        // Step 2: Read remaining header bytes (20 bytes after 2 magic bytes)
        val headerRemainder = ByteArray(Packet.HEADER_SIZE - 2)
        readFully(headerRemainder)

        val headerBuffer = ByteBuffer.wrap(headerRemainder)
        val version = headerBuffer.get()
        if (version != Packet.PROTOCOL_VERSION) {
            // Version mismatch, attempt resync on next call
            throw IOException("Unsupported protocol version: $version")
        }

        val typeId = headerBuffer.get()
        val type = MessageType.fromId(typeId) ?: run {
            throw IOException("Unknown message type: 0x%02X".format(typeId))
        }

        val sessionId = headerBuffer.getLong()
        val sequenceNumber = headerBuffer.getLong()
        val payloadLength = headerBuffer.getShort().toInt() and 0xFFFF

        if (payloadLength > Packet.MAX_PAYLOAD_SIZE) {
            throw IOException("Payload length $payloadLength exceeds limit ${Packet.MAX_PAYLOAD_SIZE}")
        }

        // Step 3: Read payload
        val payload = ByteArray(payloadLength)
        if (payloadLength > 0) {
            readFully(payload)
        }

        return Packet(
            type = type,
            sessionId = sessionId,
            sequenceNumber = sequenceNumber,
            payload = payload,
            version = version
        )
    }

    /**
     * Scans stream byte-by-byte until MAGIC_BYTE_1 (0x42) followed by MAGIC_BYTE_2 (0x4C) is found.
     */
    @Throws(IOException::class)
    private fun synchronizeToMagic() {
        while (true) {
            val b1 = inputStream.read()
            if (b1 == -1) throw EOFException("End of stream while synchronizing to magic bytes")
            if (b1.toByte() == Packet.MAGIC_BYTE_1) {
                val b2 = inputStream.read()
                if (b2 == -1) throw EOFException("End of stream while synchronizing to second magic byte")
                if (b2.toByte() == Packet.MAGIC_BYTE_2) {
                    return // Synchronized!
                }
            }
        }
    }

    @Throws(IOException::class)
    private fun readFully(buffer: ByteArray) {
        var offset = 0
        while (offset < buffer.size) {
            val count = inputStream.read(buffer, offset, buffer.size - offset)
            if (count == -1) {
                throw EOFException("End of stream while reading packet (expected ${buffer.size}, read $offset)")
            }
            offset += count
        }
    }
}
