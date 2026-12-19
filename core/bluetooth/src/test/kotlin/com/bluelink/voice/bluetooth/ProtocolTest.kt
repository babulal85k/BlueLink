package com.bluelink.voice.bluetooth

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class ProtocolTest {

    @Test
    fun testHelloMessageSerialization() {
        val original = ProtocolMessage.Hello("Pixel 8 Pro")
        val bytes = original.serialize()

        val parsed = ProtocolFraming.readMessage(ByteArrayInputStream(bytes))
        assertNotNull(parsed)
        assertTrue(parsed is ProtocolMessage.Hello)
        assertEquals("Pixel 8 Pro", (parsed as ProtocolMessage.Hello).deviceName)
    }

    @Test
    fun testHeartbeatSerialization() {
        val timestamp = 1700000000123L
        val original = ProtocolMessage.Heartbeat(timestamp)
        val bytes = original.serialize()

        val parsed = ProtocolFraming.readMessage(ByteArrayInputStream(bytes))
        assertNotNull(parsed)
        assertTrue(parsed is ProtocolMessage.Heartbeat)
        assertEquals(timestamp, (parsed as ProtocolMessage.Heartbeat).timestamp)
    }

    @Test
    fun testCallRequestAcceptRejectEnd() {
        // CALL_REQUEST
        val req = ProtocolMessage.CallRequest("Alice")
        val parsedReq = ProtocolFraming.readMessage(ByteArrayInputStream(req.serialize())) as ProtocolMessage.CallRequest
        assertEquals("Alice", parsedReq.callerName)

        // CALL_ACCEPT
        val accept = ProtocolMessage.CallAccept
        val parsedAccept = ProtocolFraming.readMessage(ByteArrayInputStream(accept.serialize()))
        assertTrue(parsedAccept is ProtocolMessage.CallAccept)

        // CALL_REJECT
        val reject = ProtocolMessage.CallReject("Busy")
        val parsedReject = ProtocolFraming.readMessage(ByteArrayInputStream(reject.serialize())) as ProtocolMessage.CallReject
        assertEquals("Busy", parsedReject.reason)

        // CALL_END
        val end = ProtocolMessage.CallEnd("Call finished")
        val parsedEnd = ProtocolFraming.readMessage(ByteArrayInputStream(end.serialize())) as ProtocolMessage.CallEnd
        assertEquals("Call finished", parsedEnd.reason)
    }

    @Test
    fun testAudioFrameSerialization() {
        val opusPayload = byteArrayOf(0x01, 0x02, 0x03, 0x04, 0x05, 0x7F)
        val original = ProtocolMessage.AudioFrame(sequenceNumber = 42, opusData = opusPayload)
        val bytes = original.serialize()

        val parsed = ProtocolFraming.readMessage(ByteArrayInputStream(bytes))
        assertNotNull(parsed)
        assertTrue(parsed is ProtocolMessage.AudioFrame)
        val parsedFrame = parsed as ProtocolMessage.AudioFrame
        assertEquals(42, parsedFrame.sequenceNumber)
        assertArrayEquals(opusPayload, parsedFrame.opusData)
    }

    @Test
    fun testStreamSynchronizationWithGarbageBytes() {
        val out = ByteArrayOutputStream()
        // Inject garbage bytes before valid message
        out.write(byteArrayOf(0x00.toByte(), 0x11.toByte(), 0x42.toByte(), 0x22.toByte(), 0x33.toByte()))

        // Valid message
        val hello = ProtocolMessage.Hello("Phone B")
        out.write(hello.serialize())

        // Another garbage byte and another valid message
        out.write(0x55)
        val heartbeat = ProtocolMessage.Heartbeat(99999L)
        out.write(heartbeat.serialize())

        val input = ByteArrayInputStream(out.toByteArray())

        val msg1 = ProtocolFraming.readMessage(input)
        assertNotNull(msg1)
        assertTrue(msg1 is ProtocolMessage.Hello)
        assertEquals("Phone B", (msg1 as ProtocolMessage.Hello).deviceName)

        val msg2 = ProtocolFraming.readMessage(input)
        assertNotNull(msg2)
        assertTrue(msg2 is ProtocolMessage.Heartbeat)
        assertEquals(99999L, (msg2 as ProtocolMessage.Heartbeat).timestamp)
    }
}
