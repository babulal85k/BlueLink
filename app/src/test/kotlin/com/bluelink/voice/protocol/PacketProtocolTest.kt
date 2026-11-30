package com.bluelink.voice.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class PacketProtocolTest {

    @Test
    fun testPacketEncodeDecodeRoundtrip() {
        val payload = byteArrayOf(0x10, 0x20, 0x30, 0x40, 0x50, 0x60)
        val packet = Packet(
            type = MessageType.CALL_REQUEST,
            sessionId = 123456789L,
            sequenceNumber = 42L,
            payload = payload
        )

        val encoded = PacketCodec.encode(packet)
        assertEquals(Packet.HEADER_SIZE + payload.size, encoded.size)

        val decoded = PacketCodec.decode(encoded)
        assertEquals(MessageType.CALL_REQUEST, decoded.type)
        assertEquals(123456789L, decoded.sessionId)
        assertEquals(42L, decoded.sequenceNumber)
        assertArrayEquals(payload, decoded.payload)
    }

    @Test
    fun testEmptyPayloadPacket() {
        val packet = Packet(
            type = MessageType.PTT_START,
            sessionId = 987654321L,
            sequenceNumber = 1L,
            payload = ByteArray(0)
        )

        val encoded = PacketCodec.encode(packet)
        assertEquals(Packet.HEADER_SIZE, encoded.size)

        val decoded = PacketCodec.decode(encoded)
        assertEquals(MessageType.PTT_START, decoded.type)
        assertEquals(0, decoded.payload.size)
    }

    @Test
    fun testPacketReaderWithSynchronizationRecovery() {
        val out = ByteArrayOutputStream()

        // Write corrupted/garbage bytes first
        out.write(byteArrayOf(0x00, 0xFF.toByte(), 0x42, 0x11, 0x77))

        // Write first valid packet
        val packet1 = Packet(
            type = MessageType.HELLO,
            sessionId = 111L,
            sequenceNumber = 1L,
            payload = "Hello Phone".toByteArray(Charsets.UTF_8)
        )
        out.write(PacketCodec.encode(packet1))

        // Write garbage byte between packets
        out.write(0xAA.toByte().toInt())

        // Write second valid packet
        val packet2 = Packet(
            type = MessageType.HEARTBEAT,
            sessionId = 111L,
            sequenceNumber = 2L,
            payload = ByteArray(0)
        )
        out.write(PacketCodec.encode(packet2))

        val reader = PacketReader(ByteArrayInputStream(out.toByteArray()))

        val read1 = reader.readPacket()
        assertNotNull(read1)
        assertEquals(MessageType.HELLO, read1.type)
        assertEquals("Hello Phone", String(read1.payload, Charsets.UTF_8))

        val read2 = reader.readPacket()
        assertNotNull(read2)
        assertEquals(MessageType.HEARTBEAT, read2.type)
        assertEquals(2L, read2.sequenceNumber)
    }

    @Test
    fun testAllMessageTypesMapping() {
        for (type in MessageType.entries) {
            val resolved = MessageType.fromId(type.id)
            assertEquals("MessageType roundtrip failed for $type", type, resolved)
        }
    }
}
