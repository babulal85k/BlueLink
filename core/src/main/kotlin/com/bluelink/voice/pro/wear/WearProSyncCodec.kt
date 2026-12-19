package com.bluelink.voice.pro.wear

import com.bluelink.voice.pro.preferences.NotificationProfile
import java.nio.ByteBuffer
import java.nio.ByteOrder

data class WearTrustedShortcut(
    val address: String,
    val displayName: String,
    val isVerified: Boolean,
    val groupTag: String = ""
)

/**
 * Compact encrypted snapshot exchanged between BlueLink Pro Phone and BlueLink Pro Wear OS
 * over the authenticated AES-256-GCM Bluetooth RFCOMM channel (100% offline).
 */
data class WearProSyncPayload(
    val notificationProfile: NotificationProfile,
    val activeGroupName: String?,
    val activeGroupMemberCount: Int,
    val verifiedContactCount: Int,
    val pinnedShortcuts: List<WearTrustedShortcut>,
    val syncedAtMs: Long
) {
    fun encode(): ByteArray {
        val groupBytes = (activeGroupName ?: "").toByteArray(Charsets.UTF_8).take(64).toByteArray()
        val limitedShortcuts = pinnedShortcuts.take(MAX_SHORTCUTS)
        val encodedShortcuts = limitedShortcuts.map { sc ->
            Triple(
                sc.address.trim().uppercase().toByteArray(Charsets.UTF_8).take(32).toByteArray(),
                sc.displayName.toByteArray(Charsets.UTF_8).take(48).toByteArray(),
                sc.groupTag.toByteArray(Charsets.UTF_8).take(32).toByteArray()
            ) to sc.isVerified
        }

        val shortcutsSize = encodedShortcuts.sumOf { (parts, _) ->
            2 + parts.first.size + 2 + parts.second.size + 2 + parts.third.size + 1
        }
        val total = 1 + 1 + 2 + groupBytes.size + 2 + 2 + 1 + shortcutsSize + 8
        val buf = ByteBuffer.allocate(total).order(ByteOrder.BIG_ENDIAN)
        buf.put(VERSION)
        buf.put(notificationProfile.ordinal.toByte())
        buf.putShort(groupBytes.size.toShort())
        buf.put(groupBytes)
        buf.putShort(activeGroupMemberCount.coerceIn(0, 255).toShort())
        buf.putShort(verifiedContactCount.coerceIn(0, 1000).toShort())
        buf.put(encodedShortcuts.size.toByte())
        for ((parts, verified) in encodedShortcuts) {
            buf.putShort(parts.first.size.toShort())
            buf.put(parts.first)
            buf.putShort(parts.second.size.toShort())
            buf.put(parts.second)
            buf.putShort(parts.third.size.toShort())
            buf.put(parts.third)
            buf.put(if (verified) 0x01 else 0x00)
        }
        buf.putLong(syncedAtMs)
        return buf.array()
    }

    companion object {
        private const val VERSION: Byte = 0x01
        const val MAX_SHORTCUTS = 8

        fun decode(bytes: ByteArray): WearProSyncPayload? {
            if (bytes.size < 17) return null
            return try {
                val buf = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
                if (buf.get() != VERSION) return null
                val profileIdx = buf.get().toInt() and 0xFF
                val profile = NotificationProfile.entries.getOrElse(profileIdx) { NotificationProfile.STANDARD }
                val gLen = buf.short.toInt() and 0xFFFF
                if (gLen > 64 || buf.remaining() < gLen + 13) return null
                val gBytes = ByteArray(gLen).also { buf.get(it) }
                val groupName = String(gBytes, Charsets.UTF_8).takeIf { it.isNotBlank() }
                val memberCount = buf.short.toInt() and 0xFFFF
                val verifiedCount = buf.short.toInt() and 0xFFFF
                val shortcutCount = (buf.get().toInt() and 0xFF).coerceAtMost(MAX_SHORTCUTS)
                val shortcuts = mutableListOf<WearTrustedShortcut>()
                repeat(shortcutCount) {
                    val addr = readStr(buf, 32) ?: return null
                    val name = readStr(buf, 48) ?: return null
                    val tag = readStr(buf, 32) ?: return null
                    if (buf.remaining() < 1) return null
                    val verified = buf.get() == 0x01.toByte()
                    shortcuts.add(WearTrustedShortcut(addr, name, verified, tag))
                }
                if (buf.remaining() < 8) return null
                val syncedAt = buf.long
                WearProSyncPayload(
                    notificationProfile = profile,
                    activeGroupName = groupName,
                    activeGroupMemberCount = memberCount,
                    verifiedContactCount = verifiedCount,
                    pinnedShortcuts = shortcuts,
                    syncedAtMs = syncedAt
                )
            } catch (_: Exception) {
                null
            }
        }

        private fun readStr(buf: ByteBuffer, maxLen: Int): String? {
            if (buf.remaining() < 2) return null
            val len = buf.short.toInt() and 0xFFFF
            if (len > maxLen || buf.remaining() < len) return null
            val b = ByteArray(len).also { buf.get(it) }
            return String(b, Charsets.UTF_8)
        }
    }
}
