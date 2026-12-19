package com.bluelink.voice.bluetooth

import com.bluelink.voice.common.Constants
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream

object ProtocolFraming {

    /**
     * Reads the next ProtocolMessage from [inputStream].
     * Synchronizes on magic bytes 0x42, 0x4C.
     * Returns null when stream reaches EOF or connection is terminated.
     */
    fun readMessage(inputStream: InputStream): ProtocolMessage? {
        while (true) {
            // Step 1: Synchronize to MAGIC_BYTE_1 (0x42)
            var b = inputStream.read()
            if (b == -1) return null
            if (b.toByte() != Constants.MAGIC_BYTE_1) {
                continue
            }

            // Step 2: Check MAGIC_BYTE_2 (0x4C)
            b = inputStream.read()
            if (b == -1) return null
            if (b.toByte() != Constants.MAGIC_BYTE_2) {
                // If this byte was MAGIC_BYTE_1, we might be starting the sequence
                if (b.toByte() == Constants.MAGIC_BYTE_1) {
                    val next = inputStream.read()
                    if (next == -1) return null
                    if (next.toByte() != Constants.MAGIC_BYTE_2) continue
                } else {
                    continue
                }
            }

            // Step 3: Read message type
            val typeByte = inputStream.read()
            if (typeByte == -1) return null
            val messageType = MessageType.fromByte(typeByte.toByte()) ?: continue

            // Step 4: Read payload length (2 bytes, big-endian)
            val len1 = inputStream.read()
            if (len1 == -1) return null
            val len2 = inputStream.read()
            if (len2 == -1) return null
            val payloadLength = ((len1 and 0xFF) shl 8) or (len2 and 0xFF)

            if (payloadLength < 0 || payloadLength > ProtocolMessage.MAX_PAYLOAD_SIZE) {
                // Invalid length, resync
                continue
            }

            // Step 5: Read exactly payloadLength bytes
            val payload = ByteArray(payloadLength)
            var bytesRead = 0
            var error = false
            while (bytesRead < payloadLength) {
                val count = inputStream.read(payload, bytesRead, payloadLength - bytesRead)
                if (count == -1) {
                    error = true
                    break
                }
                bytesRead += count
            }
            if (error) return null

            return try {
                ProtocolMessage.parse(messageType, payload)
            } catch (_: Exception) {
                // If payload format was corrupted, continue reading next valid frame
                null
            }
        }
    }

    /**
     * Serializes and writes a [ProtocolMessage] to [outputStream].
     */
    fun writeMessage(
        outputStream: OutputStream,
        message: ProtocolMessage,
        flush: Boolean = true
    ) {
        val serialized = message.serialize()
        synchronized(outputStream) {
            outputStream.write(serialized)
            if (flush) {
                outputStream.flush()
            }
        }
    }
}
