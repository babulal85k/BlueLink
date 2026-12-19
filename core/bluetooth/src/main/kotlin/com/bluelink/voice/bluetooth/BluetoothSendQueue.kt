package com.bluelink.voice.bluetooth

import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Thread-safe prioritized outbound message queue for Bluetooth RFCOMM.
 *
 * Priority lanes:
 * 1. Control / signaling / chat / Find envelopes (never preempted by media)
 * 2. Opus audio frames (bounded to prevent latency buildup; always preempts video)
 * 3. Latest-only video frame chunks (skipped or replaced under RFCOMM backpressure)
 */
class BluetoothSendQueue(
    private val maxAudioFrames: Int = DEFAULT_MAX_AUDIO_FRAMES,
    private val maxWriteLatencyMsForVideo: Long = DEFAULT_MAX_VIDEO_WRITE_LATENCY_MS
) {
    private val lock = ReentrantLock()
    private val notEmpty = lock.newCondition()
    private val controlQueue = ArrayDeque<ProtocolMessage>()
    private val audioQueue = ArrayDeque<ProtocolMessage.AudioFrame>()
    private val videoQueue = ArrayDeque<ProtocolMessage.VideoFrame>()

    @Volatile
    private var closed = false

    @Volatile
    private var smoothedWriteLatencyMs = 0L

    fun enqueue(message: ProtocolMessage): Boolean {
        if (message is ProtocolMessage.VideoFrame) {
            return enqueueVideoChunks(listOf(message))
        }
        lock.withLock {
            if (closed) return false
            when (message) {
                is ProtocolMessage.AudioFrame -> {
                    if (audioQueue.size >= maxAudioFrames) {
                        audioQueue.removeFirst()
                    }
                    audioQueue.addLast(message)
                }
                is ProtocolMessage.Heartbeat -> {
                    // Coalesce redundant queued heartbeats when link is busy
                    if (controlQueue.any { it is ProtocolMessage.Heartbeat }) {
                        return true
                    }
                    controlQueue.addLast(message)
                }
                else -> {
                    controlQueue.addLast(message)
                }
            }
            notEmpty.signalAll()
            return true
        }
    }

    fun enqueueVideoChunks(chunks: List<ProtocolMessage.VideoFrame>): Boolean {
        if (chunks.isEmpty()) return false
        lock.withLock {
            if (closed) return false
            if (isVideoBackpressuredLocked()) {
                return false
            }
            for (chunk in chunks) {
                videoQueue.addLast(chunk)
            }
            notEmpty.signalAll()
            return true
        }
    }

    fun isVideoBackpressured(): Boolean {
        lock.withLock {
            if (closed) return true
            return isVideoBackpressuredLocked()
        }
    }

    private fun isVideoBackpressuredLocked(): Boolean {
        return videoQueue.isNotEmpty() ||
            audioQueue.size >= 2 ||
            controlQueue.size >= 4 ||
            smoothedWriteLatencyMs > maxWriteLatencyMsForVideo
    }

    /**
     * Blocks until a message is available or queue is closed.
     * Returns null only after [close] is called.
     */
    fun takeNext(): QueuedOutbound? {
        lock.withLock {
            while (!closed && controlQueue.isEmpty() && audioQueue.isEmpty() && videoQueue.isEmpty()) {
                try {
                    notEmpty.await(200L, TimeUnit.MILLISECONDS)
                } catch (_: InterruptedException) {
                    if (closed) return null
                }
            }
            if (closed) return null
            return popNextLocked()
        }
    }

    /**
     * Non-blocking poll for unit tests and inspection.
     */
    fun pollNext(): QueuedOutbound? {
        lock.withLock {
            if (controlQueue.isEmpty() && audioQueue.isEmpty() && videoQueue.isEmpty()) {
                return null
            }
            return popNextLocked()
        }
    }

    private fun popNextLocked(): QueuedOutbound {
        val message = when {
            controlQueue.isNotEmpty() -> controlQueue.removeFirst()
            audioQueue.isNotEmpty() -> audioQueue.removeFirst()
            else -> videoQueue.removeFirst()
        }
        val queueEmptyAfterTake = controlQueue.isEmpty() && audioQueue.isEmpty() && videoQueue.isEmpty()
        val flushImmediately = queueEmptyAfterTake ||
            (message !is ProtocolMessage.AudioFrame && message !is ProtocolMessage.VideoFrame) ||
            (message is ProtocolMessage.VideoFrame && message.chunkIndex == message.totalChunks - 1)
        return QueuedOutbound(message = message, flushAfterWrite = flushImmediately)
    }

    fun recordWriteDurationMs(durationMs: Long) {
        val clamped = durationMs.coerceIn(0L, 1000L)
        smoothedWriteLatencyMs = ((smoothedWriteLatencyMs * 3L) + clamped) / 4L
    }

    fun close() {
        lock.withLock {
            closed = true
            controlQueue.clear()
            audioQueue.clear()
            videoQueue.clear()
            notEmpty.signalAll()
        }
    }

    data class QueuedOutbound(
        val message: ProtocolMessage,
        val flushAfterWrite: Boolean
    )

    companion object {
        const val DEFAULT_MAX_AUDIO_FRAMES = 6
        const val DEFAULT_MAX_VIDEO_WRITE_LATENCY_MS = 55L
    }
}
