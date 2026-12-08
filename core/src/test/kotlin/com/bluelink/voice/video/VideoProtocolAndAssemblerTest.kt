package com.bluelink.voice.video

import com.bluelink.voice.bluetooth.ProtocolFraming
import com.bluelink.voice.bluetooth.ProtocolMessage
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4
import java.io.ByteArrayInputStream

@RunWith(JUnit4::class)
class VideoProtocolAndAssemblerTest {

    @Test
    fun testVideoCallRequestAndToggleSerializationRoundTrip() {
        val request = ProtocolMessage.VideoCallRequest("Pixel 9 Pro")
        val parsedReq = ProtocolFraming.readMessage(ByteArrayInputStream(request.serialize()))
        assertTrue(parsedReq is ProtocolMessage.VideoCallRequest)
        assertEquals("Pixel 9 Pro", (parsedReq as ProtocolMessage.VideoCallRequest).callerName)

        val toggleOn = ProtocolMessage.VideoCallToggle(true)
        val parsedOn = ProtocolFraming.readMessage(ByteArrayInputStream(toggleOn.serialize()))
        assertTrue(parsedOn is ProtocolMessage.VideoCallToggle)
        assertTrue((parsedOn as ProtocolMessage.VideoCallToggle).enabled)

        val toggleOff = ProtocolMessage.VideoCallToggle(false)
        val parsedOff = ProtocolFraming.readMessage(ByteArrayInputStream(toggleOff.serialize()))
        assertTrue(parsedOff is ProtocolMessage.VideoCallToggle)
        assertFalse((parsedOff as ProtocolMessage.VideoCallToggle).enabled)
    }

    @Test
    fun testVideoFrameMaxChunkFramingRoundTrip() {
        val payload = ByteArray(ProtocolMessage.MAX_VIDEO_CHUNK_BYTES) { (it * 31).toByte() }
        val original = ProtocolMessage.VideoFrame(
            frameId = 42,
            chunkIndex = 2,
            totalChunks = 4,
            width = 320,
            height = 240,
            rotationDegrees = 270,
            frameData = payload
        )

        val rawBytes = original.serialize()
        val parsed = ProtocolFraming.readMessage(ByteArrayInputStream(rawBytes))
        assertNotNull(parsed)
        assertTrue(parsed is ProtocolMessage.VideoFrame)

        val frame = parsed as ProtocolMessage.VideoFrame
        assertEquals(42, frame.frameId)
        assertEquals(2, frame.chunkIndex)
        assertEquals(4, frame.totalChunks)
        assertEquals(320, frame.width)
        assertEquals(240, frame.height)
        assertEquals(270, frame.rotationDegrees)
        assertArrayEquals(payload, frame.frameData)
        assertTrue(
            ProtocolMessage.VIDEO_FRAME_HEADER_SIZE + frame.frameData.size <= ProtocolMessage.MAX_PAYLOAD_SIZE
        )
    }

    @Test
    fun testAssemblerSingleChunkFastPath() {
        val assembler = VideoFrameAssembler()
        val data = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x01, 0x02, 0xFF.toByte(), 0xD9.toByte())

        val assembled = assembler.onChunk(
            ProtocolMessage.VideoFrame(
                frameId = 1,
                chunkIndex = 0,
                totalChunks = 1,
                width = 320,
                height = 240,
                rotationDegrees = 90,
                frameData = data
            )
        )

        assertNotNull(assembled)
        assertEquals(1, assembled!!.frameId)
        assertEquals(320, assembled.width)
        assertEquals(240, assembled.height)
        assertEquals(90, assembled.rotationDegrees)
        assertArrayEquals(data, assembled.imageBytes)
    }

    @Test
    fun testAssemblerMultiChunkOutOfOrderReassembly() {
        val assembler = VideoFrameAssembler()
        val part0 = byteArrayOf(1, 2, 3)
        val part1 = byteArrayOf(4, 5, 6, 7)
        val part2 = byteArrayOf(8, 9)

        assertNull(
            assembler.onChunk(ProtocolMessage.VideoFrame(10, 0, 3, 240, 320, 0, part0))
        )
        // Duplicate chunk 0 should not prematurely complete
        assertNull(
            assembler.onChunk(ProtocolMessage.VideoFrame(10, 0, 3, 240, 320, 0, part0))
        )
        assertNull(
            assembler.onChunk(ProtocolMessage.VideoFrame(10, 2, 3, 240, 320, 0, part2))
        )

        val assembled = assembler.onChunk(
            ProtocolMessage.VideoFrame(10, 1, 3, 240, 320, 0, part1)
        )
        assertNotNull(assembled)
        assertEquals(10, assembled!!.frameId)
        assertArrayEquals(byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9), assembled.imageBytes)
    }

    @Test
    fun testAssemblerDropsOlderIncompleteFrameAndRejectsStaleChunks() {
        val assembler = VideoFrameAssembler()

        // Start frame 20 (missing chunk 1)
        assertNull(
            assembler.onChunk(ProtocolMessage.VideoFrame(20, 0, 2, 320, 240, 90, byteArrayOf(10, 11)))
        )

        // Newer frame 21 arrives and completes cleanly
        val frame21 = assembler.onChunk(
            ProtocolMessage.VideoFrame(21, 0, 1, 320, 240, 90, byteArrayOf(21, 22))
        )
        assertNotNull(frame21)
        assertEquals(21, frame21!!.frameId)

        // Stale chunk from frame 20 must be ignored
        assertNull(
            assembler.onChunk(ProtocolMessage.VideoFrame(20, 1, 2, 320, 240, 90, byteArrayOf(12, 13)))
        )

        // Reset allows restarting frame IDs from 1
        assembler.reset()
        val restarted = assembler.onChunk(
            ProtocolMessage.VideoFrame(1, 0, 1, 320, 240, 0, byteArrayOf(99))
        )
        assertNotNull(restarted)
        assertEquals(1, restarted!!.frameId)
    }
}
