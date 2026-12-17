package com.bluelink.voice.chat

import com.bluelink.voice.bluetooth.AutoConnectSettings
import com.bluelink.voice.common.BluetoothConnectionState
import com.bluelink.voice.common.BluetoothDeviceModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatContactTest {

    @Test
    fun buildChatContacts_includesAllPairedDevicesAndSortsLikeWhatsApp() {
        val alice = BluetoothDeviceModel("Alice Phone", "AA:00:00:00:00:01", isBonded = true)
        val bob = BluetoothDeviceModel("Bob Watch", "AA:00:00:00:00:02", isBonded = true)
        val charlie = BluetoothDeviceModel("Charlie Pixel", "AA:00:00:00:00:03", isBonded = true)
        val dave = BluetoothDeviceModel("Dave Tablet", "AA:00:00:00:00:04", isBonded = true)

        val bobUnreadMsg = ChatMessage(
            id = "m1",
            peerAddress = bob.address,
            peerName = bob.name,
            isOutgoing = false,
            timestampMs = 1_000L,
            text = "Are you nearby?"
        )
        val charlieRecentMsg = ChatMessage(
            id = "m2",
            peerAddress = charlie.address,
            peerName = charlie.name,
            isOutgoing = true,
            timestampMs = 2_000L,
            text = "On my way"
        )

        val contacts = buildChatContacts(
            pairedDevices = listOf(dave, alice, charlie, bob),
            messagesByPeer = mapOf(
                bob.address to listOf(bobUnreadMsg),
                charlie.address to listOf(charlieRecentMsg)
            ),
            unreadCounts = mapOf(bob.address to 2),
            connectionState = BluetoothConnectionState.Connected(alice),
            authorizedAddresses = setOf(alice.address, bob.address),
            autoConnectSettings = AutoConnectSettings(
                isAutoConnectEnabled = true,
                excludedAddresses = setOf(dave.address)
            )
        )

        assertEquals(4, contacts.size)
        // 1. Bob has unread messages
        assertEquals(bob.address, contacts[0].device.address)
        assertEquals(2, contacts[0].unreadCount)
        assertEquals("Are you nearby?", contacts[0].lastMessagePreview)

        // 2. Charlie has the most recent chat history (no unread)
        assertEquals(charlie.address, contacts[1].device.address)
        assertEquals("You: On my way", contacts[1].lastMessagePreview)

        // 3. Alice is currently connected & verified (no messages yet)
        assertEquals(alice.address, contacts[2].device.address)
        assertTrue(contacts[2].isConnected)
        assertTrue(contacts[2].isVerified)
        assertTrue(contacts[2].isAutoConnectEnabled)
        assertEquals("Connected • Tap to chat", contacts[2].lastMessagePreview)

        // 4. Dave is paired with no messages and excluded from auto-connect
        assertEquals(dave.address, contacts[3].device.address)
        assertFalse(contacts[3].isConnected)
        assertFalse(contacts[3].isAutoConnectEnabled)
        assertEquals("Tap to start encrypted chat", contacts[3].lastMessagePreview)
    }

    @Test
    fun contactPreview_formatsMediaAndInitialsProperly() {
        val peer = BluetoothDeviceModel("Babu Mandal", "BB:CC:DD:EE:FF:01", isBonded = true)
        val photoAttachment = ChatMediaAttachment(
            mediaId = "img1",
            mediaType = ChatMediaType.IMAGE,
            localFilePath = null,
            mimeType = "image/webp",
            width = 720,
            height = 720,
            durationMs = 0L,
            originalSizeBytes = 10_000L,
            optimizedSizeBytes = 2_000L,
            sha256Hex = "abcd"
        )
        val msg = ChatMessage(
            id = "m-img",
            peerAddress = peer.address,
            peerName = peer.name,
            isOutgoing = true,
            timestampMs = 5_000L,
            text = "Look at this!",
            media = photoAttachment
        )
        val contact = ChatContactSummary(device = peer, lastMessage = msg)

        assertEquals("BM", contact.initials)
        assertEquals("You: Photo: Look at this!", contact.lastMessagePreview)
        assertEquals("PI", computeContactInitials("Pixel"))
        assertEquals("?", computeContactInitials("   "))
    }
}
