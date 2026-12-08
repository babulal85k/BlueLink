package com.bluelink.voice.chat

import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest

/**
 * Binary wire codec and integrity helpers for BlueLink offline encrypted chat and chunked media.
 * All encoded wire payloads stay comfortably below SecureLocationPacket.MAX_CIPHERTEXT_SIZE (3900)
 * and ProtocolMessage.MAX_PAYLOAD_SIZE (4096).
 */
object ChatCodec {
    private const val WIRE_VERSION: Byte = 0x01

    const val CHUNK_SIZE_BYTES = 3072
    const val MAX_TEXT_BYTES = 2048
    const val MAX_CAPTION_BYTES = 512
    const val MAX_MEDIA_BYTES = 8 * 1024 * 1024

    fun encodeText(wire: ChatTextWire): ByteArray {
        val idBytes = wire.messageId.toByteArray(Charsets.UTF_8).take(64).toByteArray()
        val textBytes = truncateUtf8(wire.text, MAX_TEXT_BYTES)
        val buf = ByteBuffer.allocate(1 + 2 + idBytes.size + 8 + 2 + textBytes.size)
            .order(ByteOrder.BIG_ENDIAN)
        buf.put(WIRE_VERSION)
        buf.putShort(idBytes.size.toShort())
        buf.put(idBytes)
        buf.putLong(wire.timestampMs)
        buf.putShort(textBytes.size.toShort())
        buf.put(textBytes)
        return buf.array()
    }

    fun decodeText(bytes: ByteArray): ChatTextWire? {
        if (bytes.size < 13) return null
        return try {
            val buf = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
            if (buf.get() != WIRE_VERSION) return null
            val idLen = buf.short.toInt() and 0xFFFF
            if (idLen <= 0 || idLen > 128 || buf.remaining() < idLen + 10) return null
            val idBytes = ByteArray(idLen)
            buf.get(idBytes)
            val timestamp = buf.long
            val textLen = buf.short.toInt() and 0xFFFF
            if (textLen > MAX_TEXT_BYTES || buf.remaining() != textLen) return null
            val textBytes = ByteArray(textLen)
            buf.get(textBytes)
            ChatTextWire(
                messageId = String(idBytes, Charsets.UTF_8),
                timestampMs = timestamp,
                text = String(textBytes, Charsets.UTF_8)
            )
        } catch (_: Exception) {
            null
        }
    }

    fun encodeMediaMeta(meta: ChatMediaMetaWire): ByteArray {
        val msgIdBytes = meta.messageId.toByteArray(Charsets.UTF_8).take(64).toByteArray()
        val mediaIdBytes = meta.mediaId.toByteArray(Charsets.UTF_8).take(64).toByteArray()
        val mimeBytes = meta.mimeType.toByteArray(Charsets.UTF_8).take(64).toByteArray()
        val shaBytes = meta.sha256Hex.toByteArray(Charsets.UTF_8).take(64).toByteArray()
        val captionBytes = truncateUtf8(meta.caption, MAX_CAPTION_BYTES)

        val totalSize = 1 +
            (2 + msgIdBytes.size) +
            (2 + mediaIdBytes.size) +
            1 +
            (2 + mimeBytes.size) +
            4 + 4 + 8 + 8 + 4 + 4 +
            (2 + shaBytes.size) +
            (2 + captionBytes.size) +
            8

        val buf = ByteBuffer.allocate(totalSize).order(ByteOrder.BIG_ENDIAN)
        buf.put(WIRE_VERSION)
        putShortBytes(buf, msgIdBytes)
        putShortBytes(buf, mediaIdBytes)
        buf.put(meta.mediaType.id)
        putShortBytes(buf, mimeBytes)
        buf.putInt(meta.width)
        buf.putInt(meta.height)
        buf.putLong(meta.durationMs)
        buf.putLong(meta.originalSizeBytes)
        buf.putInt(meta.totalBytes)
        buf.putInt(meta.totalChunks)
        putShortBytes(buf, shaBytes)
        putShortBytes(buf, captionBytes)
        buf.putLong(meta.timestampMs)
        return buf.array()
    }

    fun decodeMediaMeta(bytes: ByteArray): ChatMediaMetaWire? {
        if (bytes.size < 52) return null
        return try {
            val buf = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
            if (buf.get() != WIRE_VERSION) return null
            val messageId = getShortString(buf, 128) ?: return null
            val mediaId = getShortString(buf, 128) ?: return null
            if (buf.remaining() < 1) return null
            val mediaType = ChatMediaType.fromId(buf.get()) ?: return null
            if (mediaType == ChatMediaType.TEXT) return null
            val mimeType = getShortString(buf, 128) ?: return null
            if (buf.remaining() < 32) return null
            val width = buf.int
            val height = buf.int
            val durationMs = buf.long
            val originalSizeBytes = buf.long
            val totalBytes = buf.int
            val totalChunks = buf.int
            val sha256Hex = getShortString(buf, 128) ?: return null
            val caption = getShortString(buf, MAX_CAPTION_BYTES) ?: return null
            if (buf.remaining() != 8) return null
            val timestampMs = buf.long

            if (messageId.isBlank() || mediaId.isBlank()) return null
            if (totalBytes <= 0 || totalBytes > MAX_MEDIA_BYTES) return null
            val expectedMinChunks = (totalBytes + CHUNK_SIZE_BYTES - 1) / CHUNK_SIZE_BYTES
            if (totalChunks < expectedMinChunks || totalChunks > 4096) return null

            ChatMediaMetaWire(
                messageId = messageId,
                mediaId = mediaId,
                mediaType = mediaType,
                mimeType = mimeType,
                width = width.coerceAtLeast(0),
                height = height.coerceAtLeast(0),
                durationMs = durationMs.coerceAtLeast(0L),
                originalSizeBytes = originalSizeBytes.coerceAtLeast(0L),
                totalBytes = totalBytes,
                totalChunks = totalChunks,
                sha256Hex = sha256Hex,
                caption = caption,
                timestampMs = timestampMs
            )
        } catch (_: Exception) {
            null
        }
    }

    fun encodeMediaChunk(chunk: ChatMediaChunkWire): ByteArray {
        val mediaIdBytes = chunk.mediaId.toByteArray(Charsets.UTF_8).take(64).toByteArray()
        require(chunk.data.size <= CHUNK_SIZE_BYTES) {
            "Media chunk exceeds CHUNK_SIZE_BYTES (${chunk.data.size} > $CHUNK_SIZE_BYTES)"
        }
        val buf = ByteBuffer.allocate(1 + 2 + mediaIdBytes.size + 4 + 4 + 2 + chunk.data.size)
            .order(ByteOrder.BIG_ENDIAN)
        buf.put(WIRE_VERSION)
        putShortBytes(buf, mediaIdBytes)
        buf.putInt(chunk.chunkIndex)
        buf.putInt(chunk.totalChunks)
        putShortBytes(buf, chunk.data)
        return buf.array()
    }

    fun decodeMediaChunk(bytes: ByteArray): ChatMediaChunkWire? {
        if (bytes.size < 14) return null
        return try {
            val buf = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
            if (buf.get() != WIRE_VERSION) return null
            val mediaId = getShortString(buf, 128) ?: return null
            if (buf.remaining() < 10) return null
            val chunkIndex = buf.int
            val totalChunks = buf.int
            val dataLen = buf.short.toInt() and 0xFFFF
            if (dataLen <= 0 || dataLen > CHUNK_SIZE_BYTES || buf.remaining() != dataLen) return null
            if (totalChunks <= 0 || chunkIndex < 0 || chunkIndex >= totalChunks) return null
            val data = ByteArray(dataLen)
            buf.get(data)
            ChatMediaChunkWire(
                mediaId = mediaId,
                chunkIndex = chunkIndex,
                totalChunks = totalChunks,
                data = data
            )
        } catch (_: Exception) {
            null
        }
    }

    fun encodeMediaAck(ack: ChatMediaAckWire): ByteArray {
        val msgIdBytes = ack.messageId.toByteArray(Charsets.UTF_8).take(64).toByteArray()
        val mediaIdBytes = (ack.mediaId ?: "").toByteArray(Charsets.UTF_8).take(64).toByteArray()
        val reasonBytes = truncateUtf8(ack.reason, 256)
        val buf = ByteBuffer.allocate(
            1 + (2 + msgIdBytes.size) + (2 + mediaIdBytes.size) + 1 + (2 + reasonBytes.size)
        ).order(ByteOrder.BIG_ENDIAN)
        buf.put(WIRE_VERSION)
        putShortBytes(buf, msgIdBytes)
        putShortBytes(buf, mediaIdBytes)
        buf.put(if (ack.success) 1 else 0)
        putShortBytes(buf, reasonBytes)
        return buf.array()
    }

    fun decodeMediaAck(bytes: ByteArray): ChatMediaAckWire? {
        if (bytes.size < 9) return null
        return try {
            val buf = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
            if (buf.get() != WIRE_VERSION) return null
            val messageId = getShortString(buf, 128) ?: return null
            val mediaIdRaw = getShortString(buf, 128) ?: return null
            if (buf.remaining() < 3) return null
            val success = buf.get() == 1.toByte()
            val reason = getShortString(buf, 512) ?: return null
            if (buf.hasRemaining()) return null
            ChatMediaAckWire(
                messageId = messageId,
                mediaId = mediaIdRaw.ifBlank { null },
                success = success,
                reason = reason
            )
        } catch (_: Exception) {
            null
        }
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun sha256Hex(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(8192)
        FileInputStream(file).use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                md.update(buffer, 0, read)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun extensionForMime(mimeType: String, mediaType: ChatMediaType): String {
        return when (mimeType.lowercase()) {
            "image/webp" -> "webp"
            "image/jpeg", "image/jpg" -> "jpg"
            "image/png" -> "png"
            "video/mp4" -> "mp4"
            else -> if (mediaType == ChatMediaType.VIDEO) "mp4" else "jpg"
        }
    }

    fun truncateUtf8(text: String, maxBytes: Int): ByteArray {
        val raw = text.toByteArray(Charsets.UTF_8)
        if (raw.size <= maxBytes) return raw
        var end = maxBytes
        while (end > 0 && (raw[end].toInt() and 0xC0) == 0x80) {
            end--
        }
        return raw.copyOf(end)
    }

    private fun putShortBytes(buf: ByteBuffer, data: ByteArray) {
        buf.putShort(data.size.toShort())
        if (data.isNotEmpty()) buf.put(data)
    }

    private fun getShortString(buf: ByteBuffer, maxLen: Int): String? {
        if (buf.remaining() < 2) return null
        val len = buf.short.toInt() and 0xFFFF
        if (len > maxLen || buf.remaining() < len) return null
        val bytes = ByteArray(len)
        if (len > 0) buf.get(bytes)
        return String(bytes, Charsets.UTF_8)
    }
}
