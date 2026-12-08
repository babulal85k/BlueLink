package com.bluelink.voice.chat

import com.bluelink.voice.bluetooth.ProtocolFraming
import com.bluelink.voice.bluetooth.ProtocolMessage
import com.bluelink.voice.common.BluetoothConnectionState
import com.bluelink.voice.common.BluetoothDeviceModel
import com.bluelink.voice.security.KeyExchange
import com.bluelink.voice.security.LocationPacketKind
import com.bluelink.voice.security.SecureLocationPacket
import com.bluelink.voice.security.SessionCipher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.junit.runners.JUnit4
import java.io.ByteArrayInputStream
import java.io.File

@RunWith(JUnit4::class)
class ChatProtocolAndChunkingTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun encryptedChatAndMaxChunkFitWithinProtocolFramingLimit() {
        val aliceKx = KeyExchange(isInitiator = true)
        val bobKx = KeyExchange(isInitiator = false)
        val aliceCipher = SessionCipher(aliceKx.completeKeyExchange(bobKx.localPublicKeyBytes))
        val bobCipher = SessionCipher(bobKx.completeKeyExchange(aliceKx.localPublicKeyBytes))
        val sessionId = 135792468L

        val maxText = "A".repeat(2500) // exceeds MAX_TEXT_BYTES and gets safely UTF-8 truncated
        val textWire = ChatCodec.encodeText(
            ChatTextWire(messageId = "msg-1", timestampMs = 1_700_000_000_000L, text = maxText)
        )
        val textEnvelope = SecureLocationPacket.encryptEnvelope(
            cipher = aliceCipher,
            sessionId = sessionId,
            kind = LocationPacketKind.CHAT_TEXT,
            plaintext = textWire
        )
        assertTrue(textEnvelope.size <= ProtocolMessage.MAX_PAYLOAD_SIZE)

        val framedText = ProtocolMessage.ChatText(textEnvelope).serialize()
        val parsedText = ProtocolFraming.readMessage(ByteArrayInputStream(framedText)) as ProtocolMessage.ChatText
        val decryptedText = SecureLocationPacket.decryptEnvelope(
            cipher = bobCipher,
            expectedSessionId = sessionId,
            expectedKind = LocationPacketKind.CHAT_TEXT,
            envelopeBytes = parsedText.encryptedEnvelope
        )
        val decodedText = ChatCodec.decodeText(decryptedText.payload)
        assertNotNull(decodedText)
        assertEquals("msg-1", decodedText!!.messageId)
        assertEquals(ChatCodec.MAX_TEXT_BYTES, decodedText.text.toByteArray(Charsets.UTF_8).size)

        // Max size chunk (3072 bytes)
        val chunkPayload = ByteArray(ChatCodec.CHUNK_SIZE_BYTES) { (it % 251).toByte() }
        val chunkWire = ChatCodec.encodeMediaChunk(
            ChatMediaChunkWire(
                mediaId = "media-123",
                chunkIndex = 0,
                totalChunks = 3,
                data = chunkPayload
            )
        )
        val chunkEnvelope = SecureLocationPacket.encryptEnvelope(
            cipher = aliceCipher,
            sessionId = sessionId,
            kind = LocationPacketKind.CHAT_MEDIA_CHUNK,
            plaintext = chunkWire
        )
        assertTrue(
            "Chunk envelope ${chunkEnvelope.size} exceeds MAX_PAYLOAD_SIZE",
            chunkEnvelope.size <= ProtocolMessage.MAX_PAYLOAD_SIZE
        )

        val framedChunk = ProtocolMessage.ChatMediaChunk(chunkEnvelope).serialize()
        val parsedChunk = ProtocolFraming.readMessage(ByteArrayInputStream(framedChunk)) as ProtocolMessage.ChatMediaChunk
        val decryptedChunk = SecureLocationPacket.decryptEnvelope(
            cipher = bobCipher,
            expectedSessionId = sessionId,
            expectedKind = LocationPacketKind.CHAT_MEDIA_CHUNK,
            envelopeBytes = parsedChunk.encryptedEnvelope
        )
        val decodedChunk = ChatCodec.decodeMediaChunk(decryptedChunk.payload)
        assertNotNull(decodedChunk)
        assertArrayEquals(chunkPayload, decodedChunk!!.data)

        aliceCipher.close()
        bobCipher.close()
    }

    @Test
    fun malformedChatCodecsReturnNull() {
        assertNull(ChatCodec.decodeText(byteArrayOf(0x01, 0x00)))
        assertNull(ChatCodec.decodeMediaMeta(byteArrayOf(0x02, 0x00, 0x01)))
        assertNull(ChatCodec.decodeMediaChunk(byteArrayOf(0x01, 0x00, 0x01)))
        assertNull(ChatCodec.decodeMediaAck(byteArrayOf(0x01, 0x00)))
    }

    @Test
    fun endToEndTextAndMultiChunkMediaTransferWithAckAndPersistence() = runBlocking {
        val aliceDevice = BluetoothDeviceModel(name = "AlicePhone", address = "AA:BB:CC:11:22:33", isBonded = true, isConnected = true)
        val bobDevice = BluetoothDeviceModel(name = "BobPhone", address = "DD:EE:FF:44:55:66", isBonded = true, isConnected = true)

        val transportA = FakeChatTransport(localDevice = aliceDevice, remoteDevice = bobDevice)
        val transportB = FakeChatTransport(localDevice = bobDevice, remoteDevice = aliceDevice)
        transportA.peerTransport = transportB
        transportB.peerTransport = transportA

        val dirA = tempFolder.newFolder("chat_a")
        val dirB = tempFolder.newFolder("chat_b")

        val repoA = ChatRepository(dirA, transportA, Dispatchers.IO)
        val repoB = ChatRepository(dirB, transportB, Dispatchers.IO)

        repoA.setOpenPeer(bobDevice.address)
        // Bob hasn't opened Alice's chat yet, so unread should increment
        assertTrue(repoA.sendTextMessage(bobDevice.address, bobDevice.name, "Meet by the trailhead!"))

        waitUntil {
            val bobMsgs = repoB.messagesByPeer.value[aliceDevice.address].orEmpty()
            val aliceMsgs = repoA.messagesByPeer.value[bobDevice.address].orEmpty()
            bobMsgs.size == 1 && aliceMsgs.firstOrNull()?.transferState == ChatTransferState.DELIVERED
        }

        assertEquals(1, repoB.unreadCounts.value[aliceDevice.address])
        assertEquals("Meet by the trailhead!", repoB.messagesByPeer.value[aliceDevice.address]!!.first().text)

        repoB.markPeerRead(aliceDevice.address)
        assertEquals(0, repoB.totalUnreadCount.value)

        // Create a 10 KB synthetic WebP media file (4 chunks)
        val sampleFile = File(tempFolder.newFolder("src"), "capture.webp")
        val rawMediaBytes = ByteArray(10_000) { idx -> ((idx * 17 + 3) and 0xFF).toByte() }
        sampleFile.writeBytes(rawMediaBytes)

        assertTrue(
            repoA.sendOptimizedMedia(
                peerAddress = bobDevice.address,
                peerName = bobDevice.name,
                sourceFile = sampleFile,
                mediaType = ChatMediaType.IMAGE,
                mimeType = "image/webp",
                width = 1080,
                height = 1440,
                durationMs = 0L,
                originalSizeBytes = 2_400_000L,
                caption = "Trail fork"
            )
        )

        waitUntil {
            val aliceMsgs = repoA.messagesByPeer.value[bobDevice.address].orEmpty()
            val bobMsgs = repoB.messagesByPeer.value[aliceDevice.address].orEmpty()
            aliceMsgs.size == 2 &&
                aliceMsgs[1].transferState == ChatTransferState.DELIVERED &&
                bobMsgs.size == 2 &&
                bobMsgs[1].transferState == ChatTransferState.DELIVERED
        }

        val receivedMediaMsg = repoB.messagesByPeer.value[aliceDevice.address]!![1]
        assertEquals("Trail fork", receivedMediaMsg.text)
        assertNotNull(receivedMediaMsg.media?.localFilePath)
        val receivedFile = File(receivedMediaMsg.media!!.localFilePath!!)
        assertTrue(receivedFile.exists())
        assertArrayEquals(rawMediaBytes, receivedFile.readBytes())
        assertEquals(ChatCodec.sha256Hex(rawMediaBytes), receivedMediaMsg.media.sha256Hex)

        // Verify disk persistence reloads cleanly
        repoB.cleanup()
        val reloadedRepoB = ChatRepository(dirB, transportB, Dispatchers.IO)
        assertEquals(2, reloadedRepoB.messagesByPeer.value[aliceDevice.address]?.size)

        // Verify clearConversation wipes messages & cached files
        reloadedRepoB.clearConversation(aliceDevice.address)
        assertTrue(reloadedRepoB.messagesByPeer.value[aliceDevice.address].isNullOrEmpty())
        assertFalse(receivedFile.exists())

        repoA.cleanup()
        reloadedRepoB.cleanup()
    }

    private suspend fun waitUntil(timeoutMs: Long = 3000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (predicate()) return
            kotlinx.coroutines.delay(25L)
        }
        assertTrue("Condition not satisfied within ${timeoutMs}ms", predicate())
    }

    private class FakeChatTransport(
        private val localDevice: BluetoothDeviceModel,
        remoteDevice: BluetoothDeviceModel
    ) : ChatTransport {
        var peerTransport: FakeChatTransport? = null

        private val _connectionState = MutableStateFlow<BluetoothConnectionState>(
            BluetoothConnectionState.Connected(remoteDevice)
        )
        override val connectionState: StateFlow<BluetoothConnectionState> = _connectionState.asStateFlow()

        override val isEncryptedSessionReady: StateFlow<Boolean> = MutableStateFlow(true).asStateFlow()
        override val isPeerAuthorized: StateFlow<Boolean> = MutableStateFlow(true).asStateFlow()
        override val isVoiceCallActive: StateFlow<Boolean> = MutableStateFlow(false).asStateFlow()

        private val _incomingPayloads = MutableSharedFlow<IncomingChatPayload>(extraBufferCapacity = 256)
        override val incomingPayloads: SharedFlow<IncomingChatPayload> = _incomingPayloads.asSharedFlow()

        override fun sendPacket(kind: LocationPacketKind, plaintext: ByteArray): Boolean {
            val peer = peerTransport ?: return false
            return peer._incomingPayloads.tryEmit(
                IncomingChatPayload(
                    peerAddress = localDevice.address,
                    peerName = localDevice.name,
                    kind = kind,
                    payload = plaintext
                )
            )
        }
    }
}
