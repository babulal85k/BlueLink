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
    SESSION_READY(0x17);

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

    companion object {
        const val HEADER_SIZE = 5 // 2 bytes magic + 1 byte type + 2 bytes length
        const val MAX_PAYLOAD_SIZE = 4096 // Safe upper bound for RFCOMM packets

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
                MessageType.AUDIO_FRAME -> {
                    require(payload.size >= 4) { "Audio frame payload must contain at least sequence number" }
                    val buf = ByteBuffer.wrap(payload).order(ByteOrder.BIG_ENDIAN)
                    val seq = buf.int
                    val opus = ByteArray(payload.size - 4)
                    buf.get(opus)
                    AudioFrame(seq, opus)
                }
            }
        }
    }
}
