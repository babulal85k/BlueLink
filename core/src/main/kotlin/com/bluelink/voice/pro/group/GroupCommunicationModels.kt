package com.bluelink.voice.pro.group

import java.nio.ByteBuffer
import java.nio.ByteOrder

enum class GroupMemberRole {
    HOST,
    MEMBER
}

enum class GroupMemberStatus {
    INVITED,
    CONNECTING,
    CONNECTED,
    LEFT,
    REMOVED
}

enum class LinkQualityTier {
    EXCELLENT,
    GOOD,
    FAIR,
    POOR,
    DISCONNECTED
}

data class PeerConnectionQuality(
    val address: String,
    val latencyMs: Long = 0L,
    val packetLossPercent: Float = 0f,
    val lastHeartbeatMs: Long = 0L,
    val rssiDbm: Int? = null,
    val tier: LinkQualityTier = LinkQualityTier.DISCONNECTED
) {
    companion object {
        fun classify(
            isConnected: Boolean,
            latencyMs: Long,
            packetLossPercent: Float
        ): LinkQualityTier {
            if (!isConnected) return LinkQualityTier.DISCONNECTED
            return when {
                latencyMs <= 60L && packetLossPercent < 1.0f -> LinkQualityTier.EXCELLENT
                latencyMs <= 140L && packetLossPercent < 3.5f -> LinkQualityTier.GOOD
                latencyMs <= 280L && packetLossPercent < 8.0f -> LinkQualityTier.FAIR
                else -> LinkQualityTier.POOR
            }
        }
    }
}

data class GroupMember(
    val address: String,
    val displayName: String,
    val role: GroupMemberRole = GroupMemberRole.MEMBER,
    val status: GroupMemberStatus = GroupMemberStatus.INVITED,
    val isIdentityVerified: Boolean = false,
    val isMuted: Boolean = false,
    val isSpeaking: Boolean = false,
    val quality: PeerConnectionQuality = PeerConnectionQuality(address = address)
)

data class GroupInvitation(
    val groupId: String,
    val groupName: String,
    val hostAddress: String,
    val hostName: String,
    val receivedAtMs: Long
)

data class GroupMessage(
    val messageId: String,
    val groupId: String,
    val senderAddress: String,
    val senderName: String,
    val text: String,
    val timestampMs: Long,
    val isFromMe: Boolean = false,
    val deliveredCount: Int = 0
)

enum class GroupVoiceMode {
    PUSH_TO_TALK,
    OPEN_MIC
}

data class GroupSession(
    val groupId: String,
    val name: String,
    val hostAddress: String,
    val hostName: String,
    val isLocalHost: Boolean,
    val members: List<GroupMember> = emptyList(),
    val isVoiceSessionActive: Boolean = false,
    val voiceMode: GroupVoiceMode = GroupVoiceMode.PUSH_TO_TALK,
    val isLocalMuted: Boolean = false,
    val isLocalSpeaking: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis()
) {
    val connectedMemberCount: Int
        get() = members.count { it.status == GroupMemberStatus.CONNECTED }

    val aggregateQualityTier: LinkQualityTier
        get() {
            val active = members.filter { it.status == GroupMemberStatus.CONNECTED }
            if (active.isEmpty()) return LinkQualityTier.DISCONNECTED
            return active.maxByOrNull { it.quality.tier.ordinal }?.quality?.tier
                ?: LinkQualityTier.DISCONNECTED
        }
}

enum class GroupControlAction(val id: Byte) {
    INVITE(0x01),
    JOIN_ACCEPT(0x02),
    JOIN_DECLINE(0x03),
    MEMBERSHIP_SYNC(0x04),
    LEAVE(0x05),
    VOICE_STATE(0x06),
    PING(0x07),
    PONG(0x08);

    companion object {
        fun fromId(id: Byte): GroupControlAction? = entries.firstOrNull { it.id == id }
    }
}

data class GroupControlPayload(
    val action: GroupControlAction,
    val groupId: String,
    val groupName: String,
    val senderAddress: String,
    val senderName: String,
    val detail: String = "",
    val timestampMs: Long = System.currentTimeMillis()
) {
    fun encode(): ByteArray {
        val gId = groupId.toByteArray(Charsets.UTF_8).take(64).toByteArray()
        val gName = groupName.toByteArray(Charsets.UTF_8).take(96).toByteArray()
        val sAddr = senderAddress.toByteArray(Charsets.UTF_8).take(48).toByteArray()
        val sName = senderName.toByteArray(Charsets.UTF_8).take(96).toByteArray()
        val det = detail.toByteArray(Charsets.UTF_8).take(1024).toByteArray()
        val size = 1 + 1 + 2 + gId.size + 2 + gName.size + 2 + sAddr.size + 2 + sName.size + 2 + det.size + 8
        val buf = ByteBuffer.allocate(size).order(ByteOrder.BIG_ENDIAN)
        buf.put(VERSION)
        buf.put(action.id)
        putBytes(buf, gId)
        putBytes(buf, gName)
        putBytes(buf, sAddr)
        putBytes(buf, sName)
        putBytes(buf, det)
        buf.putLong(timestampMs)
        return buf.array()
    }

    companion object {
        private const val VERSION: Byte = 0x01

        fun decode(bytes: ByteArray): GroupControlPayload? {
            if (bytes.size < 20) return null
            return try {
                val buf = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
                if (buf.get() != VERSION) return null
                val action = GroupControlAction.fromId(buf.get()) ?: return null
                val gId = readString(buf, 64) ?: return null
                val gName = readString(buf, 96) ?: return null
                val sAddr = readString(buf, 48) ?: return null
                val sName = readString(buf, 96) ?: return null
                val det = readString(buf, 1024) ?: return null
                if (buf.remaining() < 8) return null
                val ts = buf.long
                GroupControlPayload(action, gId, gName, sAddr, sName, det, ts)
            } catch (_: Exception) {
                null
            }
        }
    }
}

data class GroupChatWirePayload(
    val messageId: String,
    val groupId: String,
    val senderAddress: String,
    val senderName: String,
    val text: String,
    val timestampMs: Long
) {
    fun encode(): ByteArray {
        val mId = messageId.toByteArray(Charsets.UTF_8).take(64).toByteArray()
        val gId = groupId.toByteArray(Charsets.UTF_8).take(64).toByteArray()
        val sAddr = senderAddress.toByteArray(Charsets.UTF_8).take(48).toByteArray()
        val sName = senderName.toByteArray(Charsets.UTF_8).take(96).toByteArray()
        val txt = text.toByteArray(Charsets.UTF_8).take(2048).toByteArray()
        val size = 1 + 2 + mId.size + 2 + gId.size + 2 + sAddr.size + 2 + sName.size + 2 + txt.size + 8
        val buf = ByteBuffer.allocate(size).order(ByteOrder.BIG_ENDIAN)
        buf.put(VERSION)
        putBytes(buf, mId)
        putBytes(buf, gId)
        putBytes(buf, sAddr)
        putBytes(buf, sName)
        putBytes(buf, txt)
        buf.putLong(timestampMs)
        return buf.array()
    }

    companion object {
        private const val VERSION: Byte = 0x01

        fun decode(bytes: ByteArray): GroupChatWirePayload? {
            if (bytes.size < 19) return null
            return try {
                val buf = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
                if (buf.get() != VERSION) return null
                val mId = readString(buf, 64) ?: return null
                val gId = readString(buf, 64) ?: return null
                val sAddr = readString(buf, 48) ?: return null
                val sName = readString(buf, 96) ?: return null
                val txt = readString(buf, 2048) ?: return null
                if (buf.remaining() < 8) return null
                val ts = buf.long
                GroupChatWirePayload(mId, gId, sAddr, sName, txt, ts)
            } catch (_: Exception) {
                null
            }
        }
    }
}

data class GroupVoiceWirePayload(
    val groupId: String,
    val senderAddress: String,
    val sequenceNumber: Int,
    val opusFrame: ByteArray
) {
    fun encode(): ByteArray {
        val gId = groupId.toByteArray(Charsets.UTF_8).take(64).toByteArray()
        val sAddr = senderAddress.toByteArray(Charsets.UTF_8).take(48).toByteArray()
        val size = 1 + 2 + gId.size + 2 + sAddr.size + 4 + 2 + opusFrame.size
        val buf = ByteBuffer.allocate(size).order(ByteOrder.BIG_ENDIAN)
        buf.put(VERSION)
        putBytes(buf, gId)
        putBytes(buf, sAddr)
        buf.putInt(sequenceNumber)
        buf.putShort(opusFrame.size.toShort())
        buf.put(opusFrame)
        return buf.array()
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is GroupVoiceWirePayload) return false
        return groupId == other.groupId &&
            senderAddress == other.senderAddress &&
            sequenceNumber == other.sequenceNumber &&
            opusFrame.contentEquals(other.opusFrame)
    }

    override fun hashCode(): Int {
        var result = groupId.hashCode()
        result = 31 * result + senderAddress.hashCode()
        result = 31 * result + sequenceNumber
        result = 31 * result + opusFrame.contentHashCode()
        return result
    }

    companion object {
        private const val VERSION: Byte = 0x01

        fun decode(bytes: ByteArray): GroupVoiceWirePayload? {
            if (bytes.size < 12) return null
            return try {
                val buf = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
                if (buf.get() != VERSION) return null
                val gId = readString(buf, 64) ?: return null
                val sAddr = readString(buf, 48) ?: return null
                if (buf.remaining() < 6) return null
                val seq = buf.int
                val opusLen = buf.short.toInt() and 0xFFFF
                if (opusLen > 1200 || buf.remaining() < opusLen) return null
                val opus = ByteArray(opusLen)
                buf.get(opus)
                GroupVoiceWirePayload(gId, sAddr, seq, opus)
            } catch (_: Exception) {
                null
            }
        }
    }
}

/**
 * Saturating 16-bit PCM multi-speaker mixer for group voice sessions.
 * Combines decoded 20ms Opus PCM streams from multiple active speakers without integer wrap-around.
 */
object GroupVoiceAudioMixer {
    fun mixPcm16(streams: List<ShortArray>): ShortArray {
        if (streams.isEmpty()) return ShortArray(0)
        if (streams.size == 1) return streams.first().copyOf()
        val length = streams.maxOf { it.size }
        val mixed = ShortArray(length)
        for (i in 0 until length) {
            var sum = 0
            for (stream in streams) {
                if (i < stream.size) {
                    sum += stream[i].toInt()
                }
            }
            mixed[i] = sum.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return mixed
    }
}

private fun putBytes(buf: ByteBuffer, data: ByteArray) {
    buf.putShort(data.size.toShort())
    buf.put(data)
}

private fun readString(buf: ByteBuffer, maxLen: Int): String? {
    if (buf.remaining() < 2) return null
    val len = buf.short.toInt() and 0xFFFF
    if (len > maxLen || buf.remaining() < len) return null
    val bytes = ByteArray(len)
    buf.get(bytes)
    return String(bytes, Charsets.UTF_8)
}
