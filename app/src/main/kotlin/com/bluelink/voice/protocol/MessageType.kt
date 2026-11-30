package com.bluelink.voice.protocol

/**
 * Message types for the BlueLink RFCOMM framed binary protocol.
 */
enum class MessageType(val id: Byte) {
    HELLO(0x01),
    AUTH_CHALLENGE(0x02),
    AUTH_RESPONSE(0x03),
    SESSION_READY(0x04),

    CALL_REQUEST(0x10),
    CALL_ACCEPT(0x11),
    CALL_REJECT(0x12),
    CALL_END(0x13),
    MODE_CHANGE(0x14),

    PTT_START(0x20),
    PTT_STOP(0x21),

    AUDIO_FRAME(0x30),
    HEARTBEAT(0x40),
    DISCONNECT(0x50);

    val isControl: Boolean
        get() = this != AUDIO_FRAME

    companion object {
        private val map = entries.associateBy(MessageType::id)

        fun fromId(id: Byte): MessageType? = map[id]
    }
}
