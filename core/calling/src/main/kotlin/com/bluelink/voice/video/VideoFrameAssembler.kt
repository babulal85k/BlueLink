package com.bluelink.voice.video

import com.bluelink.voice.bluetooth.ProtocolMessage
import java.io.ByteArrayOutputStream

data class AssembledVideoFrame(
    val frameId: Int,
    val width: Int,
    val height: Int,
    val rotationDegrees: Int,
    val imageBytes: ByteArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is AssembledVideoFrame) return false
        return frameId == other.frameId &&
            width == other.width &&
            height == other.height &&
            rotationDegrees == other.rotationDegrees &&
            imageBytes.contentEquals(other.imageBytes)
    }

    override fun hashCode(): Int {
        var result = frameId
        result = 31 * result + width
        result = 31 * result + height
        result = 31 * result + rotationDegrees
        result = 31 * result + imageBytes.contentHashCode()
        return result
    }
}

/**
 * Real-time low-latency assembler for chunked RFCOMM video frames.
 * Only keeps the newest frame in flight so dropped chunks never build playback lag.
 */
class VideoFrameAssembler {

    private var activeFrameId: Int = -1
    private var activeTotalChunks: Int = 0
    private var activeWidth: Int = 0
    private var activeHeight: Int = 0
    private var activeRotation: Int = 0
    private var chunks: Array<ByteArray?> = emptyArray()
    private var receivedCount: Int = 0

    @Synchronized
    fun onChunk(chunk: ProtocolMessage.VideoFrame): AssembledVideoFrame? {
        if (chunk.totalChunks !in 1..ProtocolMessage.MAX_VIDEO_CHUNKS) return null
        if (chunk.chunkIndex !in 0 until chunk.totalChunks) return null
        if (chunk.frameData.isEmpty()) return null

        // Fast path for single-packet video frames
        if (chunk.totalChunks == 1 && chunk.chunkIndex == 0) {
            if (chunk.frameId < activeFrameId && activeFrameId - chunk.frameId < 1000) {
                return null
            }
            reset()
            activeFrameId = chunk.frameId
            return AssembledVideoFrame(
                frameId = chunk.frameId,
                width = chunk.width,
                height = chunk.height,
                rotationDegrees = chunk.rotationDegrees,
                imageBytes = chunk.frameData
            )
        }

        if (chunk.frameId != activeFrameId) {
            // Drop older incomplete frames when a newer frame starts
            if (activeFrameId != -1 && chunk.frameId < activeFrameId && activeFrameId - chunk.frameId < 1000) {
                return null
            }
            activeFrameId = chunk.frameId
            activeTotalChunks = chunk.totalChunks
            activeWidth = chunk.width
            activeHeight = chunk.height
            activeRotation = chunk.rotationDegrees
            chunks = arrayOfNulls(chunk.totalChunks)
            receivedCount = 0
        }

        if (chunk.totalChunks != activeTotalChunks) {
            reset()
            return null
        }

        if (chunks[chunk.chunkIndex] == null) {
            chunks[chunk.chunkIndex] = chunk.frameData
            receivedCount++
        }

        if (receivedCount == activeTotalChunks) {
            val out = ByteArrayOutputStream()
            for (part in chunks) {
                if (part == null) {
                    reset()
                    return null
                }
                out.write(part)
            }
            val result = AssembledVideoFrame(
                frameId = activeFrameId,
                width = activeWidth,
                height = activeHeight,
                rotationDegrees = activeRotation,
                imageBytes = out.toByteArray()
            )
            // Keep activeFrameId as watermark while clearing chunk array
            chunks = emptyArray()
            activeTotalChunks = 0
            receivedCount = 0
            return result
        }

        return null
    }

    @Synchronized
    fun reset() {
        activeFrameId = -1
        activeTotalChunks = 0
        activeWidth = 0
        activeHeight = 0
        activeRotation = 0
        chunks = emptyArray()
        receivedCount = 0
    }
}
