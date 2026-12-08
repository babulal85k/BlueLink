package com.bluelink.voice.chat

enum class ChatMediaType(val id: Byte) {
    TEXT(0x00),
    IMAGE(0x01),
    VIDEO(0x02);

    companion object {
        fun fromId(id: Byte): ChatMediaType? = entries.firstOrNull { it.id == id }
    }
}

enum class ChatTransferState {
    PENDING,
    SENDING,
    RECEIVING,
    SENT,
    DELIVERED,
    FAILED
}

data class ChatMediaAttachment(
    val mediaId: String,
    val mediaType: ChatMediaType,
    val localFilePath: String?,
    val mimeType: String,
    val width: Int,
    val height: Int,
    val durationMs: Long,
    val originalSizeBytes: Long,
    val optimizedSizeBytes: Long,
    val sha256Hex: String
)

data class ChatMessage(
    val id: String,
    val peerAddress: String,
    val peerName: String,
    val isOutgoing: Boolean,
    val timestampMs: Long,
    val text: String,
    val media: ChatMediaAttachment? = null,
    val transferState: ChatTransferState = ChatTransferState.SENT,
    val transferProgress: Float = 1f,
    val errorMessage: String? = null
)

data class ChatTextWire(
    val messageId: String,
    val timestampMs: Long,
    val text: String
)

data class ChatMediaMetaWire(
    val messageId: String,
    val mediaId: String,
    val mediaType: ChatMediaType,
    val mimeType: String,
    val width: Int,
    val height: Int,
    val durationMs: Long,
    val originalSizeBytes: Long,
    val totalBytes: Int,
    val totalChunks: Int,
    val sha256Hex: String,
    val caption: String,
    val timestampMs: Long
)

data class ChatMediaChunkWire(
    val mediaId: String,
    val chunkIndex: Int,
    val totalChunks: Int,
    val data: ByteArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ChatMediaChunkWire) return false
        return mediaId == other.mediaId &&
            chunkIndex == other.chunkIndex &&
            totalChunks == other.totalChunks &&
            data.contentEquals(other.data)
    }

    override fun hashCode(): Int {
        var result = mediaId.hashCode()
        result = 31 * result + chunkIndex
        result = 31 * result + totalChunks
        result = 31 * result + data.contentHashCode()
        return result
    }
}

data class ChatMediaAckWire(
    val messageId: String,
    val mediaId: String?,
    val success: Boolean,
    val reason: String
)
