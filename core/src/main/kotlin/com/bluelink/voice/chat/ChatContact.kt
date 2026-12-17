package com.bluelink.voice.chat

import com.bluelink.voice.bluetooth.AutoConnectSettings
import com.bluelink.voice.common.BluetoothConnectionState
import com.bluelink.voice.common.BluetoothDeviceModel
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class ChatContactSummary(
    val device: BluetoothDeviceModel,
    val lastMessage: ChatMessage? = null,
    val unreadCount: Int = 0,
    val isConnected: Boolean = false,
    val isConnecting: Boolean = false,
    val isVerified: Boolean = false,
    val isAutoConnectEnabled: Boolean = false
) {
    val displayName: String
        get() = device.name.ifBlank { device.address }

    val initials: String
        get() = computeContactInitials(displayName)

    val lastMessagePreview: String
        get() {
            val msg = lastMessage ?: return when {
                isConnected -> "Connected • Tap to chat"
                isConnecting -> "Connecting over Bluetooth..."
                else -> "Tap to start encrypted chat"
            }
            val prefix = if (msg.isOutgoing) "You: " else ""
            val body = when (msg.media?.mediaType) {
                ChatMediaType.IMAGE -> if (msg.text.isNotBlank()) "Photo: ${msg.text}" else "Photo"
                ChatMediaType.VIDEO -> if (msg.text.isNotBlank()) "Video: ${msg.text}" else "Video"
                else -> msg.text
            }
            return "$prefix$body"
        }

    fun formattedTimestamp(nowMs: Long = System.currentTimeMillis()): String {
        val ts = lastMessage?.timestampMs ?: return when {
            isConnected -> "Online"
            isConnecting -> "Connecting"
            else -> "Paired"
        }
        return formatContactTimestamp(ts, nowMs)
    }
}

fun computeContactInitials(displayName: String): String {
    val tokens = displayName
        .trim()
        .split(Regex("[\\s_-]+"))
        .filter { it.isNotEmpty() }
    return when {
        tokens.isEmpty() -> "?"
        tokens.size == 1 -> tokens[0].take(2).uppercase(Locale.getDefault())
        else -> "${tokens[0].first()}${tokens[1].first()}".uppercase(Locale.getDefault())
    }
}

fun formatContactTimestamp(timestampMs: Long, nowMs: Long = System.currentTimeMillis()): String {
    val msgCal = Calendar.getInstance().apply { timeInMillis = timestampMs }
    val nowCal = Calendar.getInstance().apply { timeInMillis = nowMs }
    val yesterdayCal = Calendar.getInstance().apply {
        timeInMillis = nowMs
        add(Calendar.DAY_OF_YEAR, -1)
    }

    val sameDay = msgCal.get(Calendar.YEAR) == nowCal.get(Calendar.YEAR) &&
        msgCal.get(Calendar.DAY_OF_YEAR) == nowCal.get(Calendar.DAY_OF_YEAR)
    val isYesterday = msgCal.get(Calendar.YEAR) == yesterdayCal.get(Calendar.YEAR) &&
        msgCal.get(Calendar.DAY_OF_YEAR) == yesterdayCal.get(Calendar.DAY_OF_YEAR)

    return when {
        sameDay -> SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(timestampMs))
        isYesterday -> "Yesterday"
        msgCal.get(Calendar.YEAR) == nowCal.get(Calendar.YEAR) ->
            SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(timestampMs))
        else -> SimpleDateFormat("dd/MM/yy", Locale.getDefault()).format(Date(timestampMs))
    }
}

fun buildChatContacts(
    pairedDevices: List<BluetoothDeviceModel>,
    messagesByPeer: Map<String, List<ChatMessage>>,
    unreadCounts: Map<String, Int>,
    connectionState: BluetoothConnectionState,
    authorizedAddresses: Set<String>,
    autoConnectSettings: AutoConnectSettings
): List<ChatContactSummary> {
    val connectedAddress = (connectionState as? BluetoothConnectionState.Connected)?.device?.address
    val connectingAddress = (connectionState as? BluetoothConnectionState.Connecting)?.address

    return pairedDevices
        .distinctBy { it.address }
        .map { device ->
            val history = messagesByPeer[device.address].orEmpty()
            val isConnected = connectedAddress == device.address || device.isConnected
            val isConnecting = !isConnected && connectingAddress == device.address
            ChatContactSummary(
                device = device.copy(isConnected = isConnected),
                lastMessage = history.lastOrNull(),
                unreadCount = unreadCounts[device.address] ?: 0,
                isConnected = isConnected,
                isConnecting = isConnecting,
                isVerified = device.address in authorizedAddresses,
                isAutoConnectEnabled = autoConnectSettings.isDeviceEnabled(device.address)
            )
        }
        .sortedWith(
            compareByDescending<ChatContactSummary> { it.unreadCount > 0 }
                .thenByDescending { it.lastMessage?.timestampMs ?: Long.MIN_VALUE }
                .thenByDescending { it.isConnected }
                .thenByDescending { it.isVerified }
                .thenBy { it.displayName.lowercase(Locale.getDefault()) }
        )
}
