package com.bluelink.voice.protocol

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import java.io.IOException
import java.io.OutputStream

/**
 * Serialized packet writer with strict priority scheduling and backpressure management.
 *
 * Guarantees:
 * 1. Exactly one dedicated worker writing to the OutputStream (no race conditions).
 * 2. Control packets (CALL_*, PTT_*, AUTH_*, HEARTBEAT) preempt Audio packets.
 * 3. Audio queue is bounded with DROP_OLDEST to eliminate latency accumulation under RFCOMM jitter.
 */
class PacketWriter(
    private val outputStream: OutputStream,
    private val scope: CoroutineScope
) : AutoCloseable {

    // High-priority unbounded channel for critical signaling messages
    private val controlChannel = Channel<Packet>(capacity = 64, onBufferOverflow = BufferOverflow.SUSPEND)

    // Bounded audio channel (5 frames = 100ms). Drops oldest frame if Bluetooth RFCOMM blocks.
    private val audioChannel = Channel<Packet>(capacity = 5, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    private var writerJob: Job? = null

    init {
        startWriter()
    }

    private fun startWriter() {
        writerJob = scope.launch(Dispatchers.IO) {
            try {
                while (isActive) {
                    // Control priority: check control channel first non-blocking
                    val controlPacket = controlChannel.tryReceive().getOrNull()
                    val packetToSend = if (controlPacket != null) {
                        controlPacket
                    } else {
                        // Wait for either control or audio packet using select
                        select {
                            controlChannel.onReceive { it }
                            audioChannel.onReceive { it }
                        }
                    }

                    writePacketDirect(packetToSend)
                }
            } catch (_: IOException) {
                // Socket disconnected or write failed
            } finally {
                controlChannel.close()
                audioChannel.close()
            }
        }
    }

    /**
     * Enqueues a packet for transmission.
     * Routes automatically to priority control queue or bounded audio queue.
     */
    fun send(packet: Packet): Boolean {
        return if (packet.type.isControl) {
            controlChannel.trySend(packet).isSuccess
        } else {
            audioChannel.trySend(packet).isSuccess
        }
    }

    suspend fun sendControlSuspending(packet: Packet) {
        controlChannel.send(packet)
    }

    @Throws(IOException::class)
    private fun writePacketDirect(packet: Packet) {
        val encodedBytes = PacketCodec.encode(packet)
        outputStream.write(encodedBytes)
        outputStream.flush()
    }

    override fun close() {
        writerJob?.cancel()
        controlChannel.close()
        audioChannel.close()
    }
}
