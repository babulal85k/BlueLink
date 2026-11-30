package com.bluelink.voice.protocol

import java.io.IOException
import java.nio.ByteBuffer

object PacketCodec {

    /**
     * Serializes a Packet into full wire bytes.
     */
    fun encode(packet: Packet): ByteArray {
        val payloadLen = packet.payload.size
        val buffer = ByteBuffer.allocate(Packet.HEADER_SIZE + payloadLen)

        buffer.put(Packet.MAGIC_BYTE_1)
        buffer.put(Packet.MAGIC_BYTE_2)
        buffer.put(packet.version)
        buffer.put(packet.type.id)
        buffer.putLong(packet.sessionId)
        buffer.putLong(packet.sequenceNumber)
        buffer.putShort(payloadLen.toShort())
        if (payloadLen > 0) {
            buffer.put(packet.payload)
        }

        return buffer.array()
    }

    /**
     * Parses a Packet from a raw byte buffer.
     */
    fun decode(bytes: ByteArray): Packet {
        if (bytes.size < Packet.HEADER_SIZE) {
            throw IOException("Packet buffer underflow: size ${bytes.size} < header size ${Packet.HEADER_SIZE}")
        }

        val buffer = ByteBuffer.wrap(bytes)
        val magic1 = buffer.get()
        val magic2 = buffer.get()

        if (magic1 != Packet.MAGIC_BYTE_1 || magic2 != Packet.MAGIC_BYTE_2) {
            throw IOException("Invalid magic bytes: 0x%02X 0x%02X".format(magic1, magic2))
        }

        val version = buffer.get()
        if (version != Packet.PROTOCOL_VERSION) {
            throw IOException("Unsupported protocol version: $version")
        }

        val typeId = buffer.get()
        val type = MessageType.fromId(typeId)
            ?: throw IOException("Unknown message type id: 0x%02X".format(typeId))

        val sessionId = buffer.getLong()
        val sequenceNumber = buffer.getLong()
        val payloadLength = buffer.getShort().toInt() and 0xFFFF

        if (payloadLength > Packet.MAX_PAYLOAD_SIZE) {
            throw IOException("Payload length exceeds maximum: $payloadLength > ${Packet.MAX_PAYLOAD_SIZE}")
        }

        val remaining = buffer.remaining()
        if (remaining < payloadLength) {
            throw IOException("Incomplete packet payload: expected $payloadLength, remaining $remaining")
        }

        val payload = ByteArray(payloadLength)
        if (payloadLength > 0) {
            buffer.get(payload)
        }

        return Packet(
            type = type,
            sessionId = sessionId,
            sequenceNumber = sequenceNumber,
            payload = payload,
            version = version
        )
    }
}
