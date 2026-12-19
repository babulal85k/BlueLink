package com.bluelink.voice.bluetooth

import com.bluelink.voice.common.Constants
import java.nio.ByteBuffer
import java.nio.ByteOrder

enum class MessageType(val typeByte: Byte) {
    HELLO(0x01),
    HEARTBEAT(0x02),
    CALL_REQUEST(0x03),
    CALL_ACCEPT(0x04),
    CALL_REJECT(0x05),
    CALL_END(0x06),
    AUDIO_FRAME(0x07),
    PTT_START(0x20),
    PTT_STOP(0x21),
    MODE_CHANGE(0x14),
    AUTH_CHALLENGE(0x15),
    AUTH_RESPONSE(0x16),
    SESSION_READY(0x17),

    // Find Friends & Family (encrypted envelopes)
    LOCATION_SHARE_REQUEST(0x30),
    LOCATION_SHARE_ACCEPT(0x31),
    LOCATION_SHARE_STOP(0x32),
    LOCATION_UPDATE(0x33),
    LOCATION_REQUEST_REFRESH(0x34),
    FIND_BLE_TOKEN(0x35),
    FIND_DEVICE_INFO(0x36),
    FIND_RING_ALERT(0x37),

    // Offline Encrypted Chat & Chunked Media
    CHAT_TEXT(0x38),
    CHAT_MEDIA_META(0x39),
    CHAT_MEDIA_CHUNK(0x3A),
    CHAT_MEDIA_ACK(0x3B),

    // Live Offline Video Call
    VIDEO_CALL_REQUEST(0x40),
    VIDEO_CALL_TOGGLE(0x41),
    VIDEO_FRAME(0x42),

    // BlueLink Pro Extensions (backward-compatible; Free clients safely ignore)
    PRO_GROUP_PACKET(0x50),
    PRO_WEAR_SYNC(0x51);

    companion object {
        fun fromByte(b: Byte): MessageType? = entries.firstOrNull { it.typeByte == b }
    }
}

sealed class ProtocolMessage(val type: MessageType) {

    abstract fun getPayload(): ByteArray

    fun serialize(): ByteArray {
        val payload = getPayload()
        val payloadLength = payload.size
        require(payloadLength <= 65535) { "Payload too large: $payloadLength" }

        val buffer = ByteBuffer.allocate(HEADER_SIZE + payloadLength)
        buffer.order(ByteOrder.BIG_ENDIAN)
        buffer.put(Constants.MAGIC_BYTE_1)
        buffer.put(Constants.MAGIC_BYTE_2)
        buffer.put(type.typeByte)
        buffer.putShort(payloadLength.toShort())
        if (payloadLength > 0) {
            buffer.put(payload)
        }
        return buffer.array()
    }

    data class Hello(val deviceName: String) : ProtocolMessage(MessageType.HELLO) {
        override fun getPayload(): ByteArray = deviceName.toByteArray(Charsets.UTF_8)
    }

    data class Heartbeat(val timestamp: Long = System.currentTimeMillis()) : ProtocolMessage(MessageType.HEARTBEAT) {
        override fun getPayload(): ByteArray {
            val buf = ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN)
            buf.putLong(timestamp)
            return buf.array()
        }
    }

    data class CallRequest(val callerName: String) : ProtocolMessage(MessageType.CALL_REQUEST) {
        override fun getPayload(): ByteArray = callerName.toByteArray(Charsets.UTF_8)
    }

    data object CallAccept : ProtocolMessage(MessageType.CALL_ACCEPT) {
        override fun getPayload(): ByteArray = ByteArray(0)
    }

    data class CallReject(val reason: String = "Declined") : ProtocolMessage(MessageType.CALL_REJECT) {
        override fun getPayload(): ByteArray = reason.toByteArray(Charsets.UTF_8)
    }

    data class CallEnd(val reason: String = "Hung up") : ProtocolMessage(MessageType.CALL_END) {
        override fun getPayload(): ByteArray = reason.toByteArray(Charsets.UTF_8)
    }

    data object PttStart : ProtocolMessage(MessageType.PTT_START) {
        override fun getPayload(): ByteArray = ByteArray(0)
    }

    data object PttStop : ProtocolMessage(MessageType.PTT_STOP) {
        override fun getPayload(): ByteArray = ByteArray(0)
    }

    data class ModeChange(val modeId: Byte) : ProtocolMessage(MessageType.MODE_CHANGE) {
        override fun getPayload(): ByteArray = byteArrayOf(modeId)
    }

    data class AuthChallenge(val keyBytes: ByteArray) : ProtocolMessage(MessageType.AUTH_CHALLENGE) {
        override fun getPayload(): ByteArray = keyBytes
        override fun equals(other: Any?): Boolean = other is AuthChallenge && keyBytes.contentEquals(other.keyBytes)
        override fun hashCode(): Int = keyBytes.contentHashCode()
    }

    data class AuthResponse(val keyBytes: ByteArray) : ProtocolMessage(MessageType.AUTH_RESPONSE) {
        override fun getPayload(): ByteArray = keyBytes
        override fun equals(other: Any?): Boolean = other is AuthResponse && keyBytes.contentEquals(other.keyBytes)
        override fun hashCode(): Int = keyBytes.contentHashCode()
    }

    data object SessionReady : ProtocolMessage(MessageType.SESSION_READY) {
        override fun getPayload(): ByteArray = ByteArray(0)
    }

    data class LocationShareRequest(val encryptedEnvelope: ByteArray) : ProtocolMessage(MessageType.LOCATION_SHARE_REQUEST) {
        override fun getPayload(): ByteArray = encryptedEnvelope
        override fun equals(other: Any?): Boolean = other is LocationShareRequest && encryptedEnvelope.contentEquals(other.encryptedEnvelope)
        override fun hashCode(): Int = encryptedEnvelope.contentHashCode()
    }

    data class LocationShareAccept(val encryptedEnvelope: ByteArray) : ProtocolMessage(MessageType.LOCATION_SHARE_ACCEPT) {
        override fun getPayload(): ByteArray = encryptedEnvelope
        override fun equals(other: Any?): Boolean = other is LocationShareAccept && encryptedEnvelope.contentEquals(other.encryptedEnvelope)
        override fun hashCode(): Int = encryptedEnvelope.contentHashCode()
    }

    data class LocationShareStop(val encryptedEnvelope: ByteArray) : ProtocolMessage(MessageType.LOCATION_SHARE_STOP) {
        override fun getPayload(): ByteArray = encryptedEnvelope
        override fun equals(other: Any?): Boolean = other is LocationShareStop && encryptedEnvelope.contentEquals(other.encryptedEnvelope)
        override fun hashCode(): Int = encryptedEnvelope.contentHashCode()
    }

    data class LocationUpdate(val encryptedEnvelope: ByteArray) : ProtocolMessage(MessageType.LOCATION_UPDATE) {
        override fun getPayload(): ByteArray = encryptedEnvelope
        override fun equals(other: Any?): Boolean = other is LocationUpdate && encryptedEnvelope.contentEquals(other.encryptedEnvelope)
        override fun hashCode(): Int = encryptedEnvelope.contentHashCode()
    }

    data class LocationRequestRefresh(val encryptedEnvelope: ByteArray) : ProtocolMessage(MessageType.LOCATION_REQUEST_REFRESH) {
        override fun getPayload(): ByteArray = encryptedEnvelope
        override fun equals(other: Any?): Boolean = other is LocationRequestRefresh && encryptedEnvelope.contentEquals(other.encryptedEnvelope)
        override fun hashCode(): Int = encryptedEnvelope.contentHashCode()
    }

    data class FindBleToken(val encryptedEnvelope: ByteArray) : ProtocolMessage(MessageType.FIND_BLE_TOKEN) {
        override fun getPayload(): ByteArray = encryptedEnvelope
        override fun equals(other: Any?): Boolean = other is FindBleToken && encryptedEnvelope.contentEquals(other.encryptedEnvelope)
        override fun hashCode(): Int = encryptedEnvelope.contentHashCode()
    }

    data class FindDeviceInfo(val encryptedEnvelope: ByteArray) : ProtocolMessage(MessageType.FIND_DEVICE_INFO) {
        override fun getPayload(): ByteArray = encryptedEnvelope
        override fun equals(other: Any?): Boolean = other is FindDeviceInfo && encryptedEnvelope.contentEquals(other.encryptedEnvelope)
        override fun hashCode(): Int = encryptedEnvelope.contentHashCode()
    }

    data class FindRingAlert(val encryptedEnvelope: ByteArray) : ProtocolMessage(MessageType.FIND_RING_ALERT) {
        override fun getPayload(): ByteArray = encryptedEnvelope
        override fun equals(other: Any?): Boolean = other is FindRingAlert && encryptedEnvelope.contentEquals(other.encryptedEnvelope)
        override fun hashCode(): Int = encryptedEnvelope.contentHashCode()
    }

    data class ChatText(val encryptedEnvelope: ByteArray) : ProtocolMessage(MessageType.CHAT_TEXT) {
        override fun getPayload(): ByteArray = encryptedEnvelope
        override fun equals(other: Any?): Boolean = other is ChatText && encryptedEnvelope.contentEquals(other.encryptedEnvelope)
        override fun hashCode(): Int = encryptedEnvelope.contentHashCode()
    }

    data class ChatMediaMeta(val encryptedEnvelope: ByteArray) : ProtocolMessage(MessageType.CHAT_MEDIA_META) {
        override fun getPayload(): ByteArray = encryptedEnvelope
        override fun equals(other: Any?): Boolean = other is ChatMediaMeta && encryptedEnvelope.contentEquals(other.encryptedEnvelope)
        override fun hashCode(): Int = encryptedEnvelope.contentHashCode()
    }

    data class ChatMediaChunk(val encryptedEnvelope: ByteArray) : ProtocolMessage(MessageType.CHAT_MEDIA_CHUNK) {
        override fun getPayload(): ByteArray = encryptedEnvelope
        override fun equals(other: Any?): Boolean = other is ChatMediaChunk && encryptedEnvelope.contentEquals(other.encryptedEnvelope)
        override fun hashCode(): Int = encryptedEnvelope.contentHashCode()
    }

    data class ChatMediaAck(val encryptedEnvelope: ByteArray) : ProtocolMessage(MessageType.CHAT_MEDIA_ACK) {
        override fun getPayload(): ByteArray = encryptedEnvelope
        override fun equals(other: Any?): Boolean = other is ChatMediaAck && encryptedEnvelope.contentEquals(other.encryptedEnvelope)
        override fun hashCode(): Int = encryptedEnvelope.contentHashCode()
    }

    data class AudioFrame(
        val sequenceNumber: Int,
        val opusData: ByteArray
    ) : ProtocolMessage(MessageType.AUDIO_FRAME) {
        override fun getPayload(): ByteArray {
            val buf = ByteBuffer.allocate(4 + opusData.size).order(ByteOrder.BIG_ENDIAN)
            buf.putInt(sequenceNumber)
            buf.put(opusData)
            return buf.array()
        }

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (javaClass != other?.javaClass) return false
            other as AudioFrame
            if (sequenceNumber != other.sequenceNumber) return false
            if (!opusData.contentEquals(other.opusData)) return false
            return true
        }

        override fun hashCode(): Int {
            var result = sequenceNumber
            result = 31 * result + opusData.contentHashCode()
            return result
        }
    }

    data class VideoCallRequest(val callerName: String) : ProtocolMessage(MessageType.VIDEO_CALL_REQUEST) {
        override fun getPayload(): ByteArray = callerName.toByteArray(Charsets.UTF_8)
    }

    data class VideoCallToggle(val enabled: Boolean) : ProtocolMessage(MessageType.VIDEO_CALL_TOGGLE) {
        override fun getPayload(): ByteArray = byteArrayOf(if (enabled) 0x01 else 0x00)
    }

    data class VideoFrame(
        val frameId: Int,
        val chunkIndex: Int,
        val totalChunks: Int,
        val width: Int,
        val height: Int,
        val rotationDegrees: Int,
        val frameData: ByteArray
    ) : ProtocolMessage(MessageType.VIDEO_FRAME) {
        override fun getPayload(): ByteArray {
            require(totalChunks in 1..MAX_VIDEO_CHUNKS) { "Invalid totalChunks: $totalChunks" }
            require(chunkIndex in 0 until totalChunks) { "Invalid chunkIndex: $chunkIndex" }
            require(frameData.size <= MAX_VIDEO_CHUNK_BYTES) {
                "Video frame chunk exceeds $MAX_VIDEO_CHUNK_BYTES bytes"
            }
            val buf = ByteBuffer.allocate(VIDEO_FRAME_HEADER_SIZE + frameData.size)
                .order(ByteOrder.BIG_ENDIAN)
            buf.putInt(frameId)
            buf.put(chunkIndex.toByte())
            buf.put(totalChunks.toByte())
            buf.putShort(width.coerceIn(0, 65535).toShort())
            buf.putShort(height.coerceIn(0, 65535).toShort())
            buf.putShort(((rotationDegrees % 360 + 360) % 360).toShort())
            buf.put(frameData)
            return buf.array()
        }

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (javaClass != other?.javaClass) return false
            other as VideoFrame
            return frameId == other.frameId &&
                chunkIndex == other.chunkIndex &&
                totalChunks == other.totalChunks &&
                width == other.width &&
                height == other.height &&
                rotationDegrees == other.rotationDegrees &&
                frameData.contentEquals(other.frameData)
        }

        override fun hashCode(): Int {
            var result = frameId
            result = 31 * result + chunkIndex
            result = 31 * result + totalChunks
            result = 31 * result + width
            result = 31 * result + height
            result = 31 * result + rotationDegrees
            result = 31 * result + frameData.contentHashCode()
            return result
        }
    }

    data class ProGroupPacket(val encryptedEnvelope: ByteArray) : ProtocolMessage(MessageType.PRO_GROUP_PACKET) {
        override fun getPayload(): ByteArray = encryptedEnvelope
        override fun equals(other: Any?): Boolean = other is ProGroupPacket && encryptedEnvelope.contentEquals(other.encryptedEnvelope)
        override fun hashCode(): Int = encryptedEnvelope.contentHashCode()
    }

    data class ProWearSync(val encryptedEnvelope: ByteArray) : ProtocolMessage(MessageType.PRO_WEAR_SYNC) {
        override fun getPayload(): ByteArray = encryptedEnvelope
        override fun equals(other: Any?): Boolean = other is ProWearSync && encryptedEnvelope.contentEquals(other.encryptedEnvelope)
        override fun hashCode(): Int = encryptedEnvelope.contentHashCode()
    }

    companion object {
        const val HEADER_SIZE = 5 // 2 bytes magic + 1 byte type + 2 bytes length
        const val MAX_PAYLOAD_SIZE = 4096 // Safe upper bound for RFCOMM packets
        const val VIDEO_FRAME_HEADER_SIZE = 12
        const val MAX_VIDEO_CHUNK_BYTES = 3400
        const val MAX_VIDEO_CHUNKS = 16

        fun parse(type: MessageType, payload: ByteArray): ProtocolMessage {
            return when (type) {
                MessageType.HELLO -> Hello(String(payload, Charsets.UTF_8))
                MessageType.HEARTBEAT -> {
                    val timestamp = if (payload.size >= 8) {
                        ByteBuffer.wrap(payload).order(ByteOrder.BIG_ENDIAN).long
                    } else {
                        System.currentTimeMillis()
                    }
                    Heartbeat(timestamp)
                }
                MessageType.CALL_REQUEST -> CallRequest(String(payload, Charsets.UTF_8))
                MessageType.CALL_ACCEPT -> CallAccept
                MessageType.CALL_REJECT -> CallReject(String(payload, Charsets.UTF_8))
                MessageType.CALL_END -> CallEnd(String(payload, Charsets.UTF_8))
                MessageType.PTT_START -> PttStart
                MessageType.PTT_STOP -> PttStop
                MessageType.MODE_CHANGE -> ModeChange(if (payload.isNotEmpty()) payload[0] else 0x01)
                MessageType.AUTH_CHALLENGE -> AuthChallenge(payload)
                MessageType.AUTH_RESPONSE -> AuthResponse(payload)
                MessageType.SESSION_READY -> SessionReady
                MessageType.LOCATION_SHARE_REQUEST -> LocationShareRequest(payload)
                MessageType.LOCATION_SHARE_ACCEPT -> LocationShareAccept(payload)
                MessageType.LOCATION_SHARE_STOP -> LocationShareStop(payload)
                MessageType.LOCATION_UPDATE -> LocationUpdate(payload)
                MessageType.LOCATION_REQUEST_REFRESH -> LocationRequestRefresh(payload)
                MessageType.FIND_BLE_TOKEN -> FindBleToken(payload)
                MessageType.FIND_DEVICE_INFO -> FindDeviceInfo(payload)
                MessageType.FIND_RING_ALERT -> FindRingAlert(payload)
                MessageType.CHAT_TEXT -> ChatText(payload)
                MessageType.CHAT_MEDIA_META -> ChatMediaMeta(payload)
                MessageType.CHAT_MEDIA_CHUNK -> ChatMediaChunk(payload)
                MessageType.CHAT_MEDIA_ACK -> ChatMediaAck(payload)
                MessageType.AUDIO_FRAME -> {
                    require(payload.size >= 4) { "Audio frame payload must contain at least sequence number" }
                    val buf = ByteBuffer.wrap(payload).order(ByteOrder.BIG_ENDIAN)
                    val seq = buf.int
                    val opus = ByteArray(payload.size - 4)
                    buf.get(opus)
                    AudioFrame(seq, opus)
                }
                MessageType.VIDEO_CALL_REQUEST -> VideoCallRequest(String(payload, Charsets.UTF_8))
                MessageType.VIDEO_CALL_TOGGLE -> VideoCallToggle(payload.isNotEmpty() && payload[0] == 0x01.toByte())
                MessageType.VIDEO_FRAME -> {
                    require(payload.size > VIDEO_FRAME_HEADER_SIZE) { "Truncated video frame payload" }
                    val buf = ByteBuffer.wrap(payload).order(ByteOrder.BIG_ENDIAN)
                    val frameId = buf.int
                    val chunkIndex = buf.get().toInt() and 0xFF
                    val totalChunks = buf.get().toInt() and 0xFF
                    val width = buf.short.toInt() and 0xFFFF
                    val height = buf.short.toInt() and 0xFFFF
                    val rotation = buf.short.toInt() and 0xFFFF
                    require(totalChunks in 1..MAX_VIDEO_CHUNKS) { "Invalid video totalChunks: $totalChunks" }
                    require(chunkIndex in 0 until totalChunks) { "Invalid video chunkIndex: $chunkIndex" }
                    val data = ByteArray(buf.remaining())
                    buf.get(data)
                    VideoFrame(frameId, chunkIndex, totalChunks, width, height, rotation, data)
                }
                MessageType.PRO_GROUP_PACKET -> ProGroupPacket(payload)
                MessageType.PRO_WEAR_SYNC -> ProWearSync(payload)
            }
        }
    }
}
