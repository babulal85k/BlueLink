package com.bluelink.voice.security

import com.bluelink.voice.bluetooth.ProtocolFraming
import com.bluelink.voice.bluetooth.ProtocolMessage
import com.bluelink.voice.location.DeviceInfoPayload
import com.bluelink.voice.location.LocationPayload
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.security.GeneralSecurityException

class SecureLocationPacketTest {

    @Test
    fun testEncryptedLocationRoundTripOverProtocolFraming() {
        val aliceKx = KeyExchange(isInitiator = true)
        val bobKx = KeyExchange(isInitiator = false)

        val aliceIdentity = DeviceIdentity.createEphemeralForTesting()
        val bobIdentity = DeviceIdentity.createEphemeralForTesting()

        val aliceBundle = SecureLocationPacket.encodeKeyBundle(aliceKx.localPublicKeyBytes, aliceIdentity.encodedPublicKey)
        val bobBundle = SecureLocationPacket.encodeKeyBundle(bobKx.localPublicKeyBytes, bobIdentity.encodedPublicKey)

        val decodedAlice = SecureLocationPacket.decodeKeyBundle(aliceBundle)!!
        val decodedBob = SecureLocationPacket.decodeKeyBundle(bobBundle)!!

        val aliceCipher = SessionCipher(aliceKx.completeKeyExchange(decodedBob.first))
        val bobCipher = SessionCipher(bobKx.completeKeyExchange(decodedAlice.first))

        val sessionId = 987654321L
        val payload = LocationPayload(
            deviceIdentity = "BL-ALICE",
            latitude = 28.613939,
            longitude = 77.209021,
            altitudeMeters = 216.5,
            accuracyMeters = 6.2f,
            headingDegrees = 145.0f,
            speedMps = 1.8f,
            timestampMs = 1_700_000_000_000L,
            sharingActive = true
        )

        val envelope = SecureLocationPacket.encryptEnvelope(
            cipher = aliceCipher,
            sessionId = sessionId,
            kind = LocationPacketKind.LOCATION_UPDATE,
            plaintext = payload.encode()
        )

        val wireBytes = ProtocolMessage.LocationUpdate(envelope).serialize()
        val parsedMsg = ProtocolFraming.readMessage(ByteArrayInputStream(wireBytes))
        assertTrue(parsedMsg is ProtocolMessage.LocationUpdate)

        val decrypted = SecureLocationPacket.decryptEnvelope(
            cipher = bobCipher,
            expectedSessionId = sessionId,
            expectedKind = LocationPacketKind.LOCATION_UPDATE,
            envelopeBytes = (parsedMsg as ProtocolMessage.LocationUpdate).encryptedEnvelope
        )

        val decodedPayload = LocationPayload.decode(decrypted.payload)
        assertNotNull(decodedPayload)
        assertEquals(payload.deviceIdentity, decodedPayload!!.deviceIdentity)
        assertEquals(payload.latitude, decodedPayload.latitude, 0.000001)
        assertEquals(payload.longitude, decodedPayload.longitude, 0.000001)
        assertEquals(payload.altitudeMeters!!, decodedPayload.altitudeMeters!!, 0.01)
        assertEquals(payload.accuracyMeters, decodedPayload.accuracyMeters, 0.01f)
        assertEquals(payload.headingDegrees!!, decodedPayload.headingDegrees!!, 0.01f)
        assertEquals(payload.speedMps!!, decodedPayload.speedMps!!, 0.01f)
        assertEquals(payload.timestampMs, decodedPayload.timestampMs)
        assertEquals(true, decodedPayload.sharingActive)

        aliceCipher.close()
        bobCipher.close()
    }

    @Test
    fun testTamperedAndReplayedLocationPacketsRejected() {
        val aliceKx = KeyExchange(isInitiator = true)
        val bobKx = KeyExchange(isInitiator = false)
        val aliceCipher = SessionCipher(aliceKx.completeKeyExchange(bobKx.localPublicKeyBytes))
        val bobCipher = SessionCipher(bobKx.completeKeyExchange(aliceKx.localPublicKeyBytes))

        val sessionId = 424242L
        val envelope1 = SecureLocationPacket.encryptEnvelope(
            cipher = aliceCipher,
            sessionId = sessionId,
            kind = LocationPacketKind.SHARE_REQUEST,
            plaintext = "Alice".toByteArray()
        )

        // Valid decryption succeeds once
        val ok = SecureLocationPacket.decryptEnvelope(
            cipher = bobCipher,
            expectedSessionId = sessionId,
            expectedKind = LocationPacketKind.SHARE_REQUEST,
            envelopeBytes = envelope1
        )
        assertArrayEquals("Alice".toByteArray(), ok.payload)

        // Replay of exact same packet must be rejected
        assertThrows(GeneralSecurityException::class.java) {
            SecureLocationPacket.decryptEnvelope(
                cipher = bobCipher,
                expectedSessionId = sessionId,
                expectedKind = LocationPacketKind.SHARE_REQUEST,
                envelopeBytes = envelope1
            )
        }

        // Tampering with packet kind byte on a fresh packet must fail AAD verification
        val envelope2 = SecureLocationPacket.encryptEnvelope(
            cipher = aliceCipher,
            sessionId = sessionId,
            kind = LocationPacketKind.SHARE_REQUEST,
            plaintext = "Alice".toByteArray()
        )
        val tampered = envelope2.copyOf()
        tampered[3] = LocationPacketKind.SHARE_ACCEPT.id
        assertThrows(GeneralSecurityException::class.java) {
            SecureLocationPacket.decryptEnvelope(
                cipher = bobCipher,
                expectedSessionId = sessionId,
                expectedKind = null,
                envelopeBytes = tampered
            )
        }

        aliceCipher.close()
        bobCipher.close()
    }

    @Test
    fun testInvalidLocationPayloadRejected() {
        assertNull(LocationPayload.decode(byteArrayOf(0x01, 0x02)))
        assertNull(DeviceInfoPayload.decode(byteArrayOf(0x01, 0x02)))
    }

    @Test
    fun testEncryptedDeviceInfoAndRingAlertRoundTrip() {
        val aliceKx = KeyExchange(isInitiator = true)
        val bobKx = KeyExchange(isInitiator = false)
        val aliceCipher = SessionCipher(aliceKx.completeKeyExchange(bobKx.localPublicKeyBytes))
        val bobCipher = SessionCipher(bobKx.completeKeyExchange(aliceKx.localPublicKeyBytes))

        val sessionId = 135792468L
        val info = DeviceInfoPayload(
            deviceName = "Pixel 9 Pro",
            deviceIdentity = "BL-A1B2C3",
            batteryPercent = 78,
            isCharging = true,
            gpsEnabled = true,
            hasLocationPermission = true,
            hasCompass = true,
            isDeviceAdminActive = true,
            peerTrustsUs = true,
            autoShareEnabled = true,
            timestampMs = 1_710_000_000_000L
        )

        val infoEnvelope = SecureLocationPacket.encryptEnvelope(
            cipher = aliceCipher,
            sessionId = sessionId,
            kind = LocationPacketKind.DEVICE_INFO,
            plaintext = info.encode()
        )
        val infoWire = ProtocolMessage.FindDeviceInfo(infoEnvelope).serialize()
        val parsedInfo = ProtocolFraming.readMessage(ByteArrayInputStream(infoWire))
        assertTrue(parsedInfo is ProtocolMessage.FindDeviceInfo)

        val decryptedInfo = SecureLocationPacket.decryptEnvelope(
            cipher = bobCipher,
            expectedSessionId = sessionId,
            expectedKind = LocationPacketKind.DEVICE_INFO,
            envelopeBytes = (parsedInfo as ProtocolMessage.FindDeviceInfo).encryptedEnvelope
        )
        val decodedInfo = DeviceInfoPayload.decode(decryptedInfo.payload)
        assertNotNull(decodedInfo)
        assertEquals("Pixel 9 Pro", decodedInfo!!.deviceName)
        assertEquals("BL-A1B2C3", decodedInfo.deviceIdentity)
        assertEquals(78, decodedInfo.batteryPercent)
        assertTrue(decodedInfo.isCharging)
        assertTrue(decodedInfo.gpsEnabled)
        assertTrue(decodedInfo.hasLocationPermission)
        assertTrue(decodedInfo.hasCompass)
        assertTrue(decodedInfo.isDeviceAdminActive)
        assertTrue(decodedInfo.peerTrustsUs)
        assertTrue(decodedInfo.autoShareEnabled)
        assertEquals(1_710_000_000_000L, decodedInfo.timestampMs)

        // Test RING_ALERT round trip
        val ringEnvelope = SecureLocationPacket.encryptEnvelope(
            cipher = aliceCipher,
            sessionId = sessionId,
            kind = LocationPacketKind.RING_ALERT,
            plaintext = "Find device ring alert".toByteArray(Charsets.UTF_8)
        )
        val ringWire = ProtocolMessage.FindRingAlert(ringEnvelope).serialize()
        val parsedRing = ProtocolFraming.readMessage(ByteArrayInputStream(ringWire))
        assertTrue(parsedRing is ProtocolMessage.FindRingAlert)

        val decryptedRing = SecureLocationPacket.decryptEnvelope(
            cipher = bobCipher,
            expectedSessionId = sessionId,
            expectedKind = LocationPacketKind.RING_ALERT,
            envelopeBytes = (parsedRing as ProtocolMessage.FindRingAlert).encryptedEnvelope
        )
        assertEquals("Find device ring alert", String(decryptedRing.payload, Charsets.UTF_8))

        // Verify negative flags decode accurately
        val lowBatteryInfo = DeviceInfoPayload(
            deviceName = "Wear Watch",
            deviceIdentity = "BL-000111",
            batteryPercent = -1,
            isCharging = false,
            gpsEnabled = false,
            hasLocationPermission = false,
            hasCompass = false,
            isDeviceAdminActive = false,
            peerTrustsUs = false,
            autoShareEnabled = false,
            timestampMs = 1_710_000_123_456L
        )
        val decodedLow = DeviceInfoPayload.decode(lowBatteryInfo.encode())!!
        assertEquals(-1, decodedLow.batteryPercent)
        assertFalse(decodedLow.isCharging)
        assertFalse(decodedLow.gpsEnabled)
        assertFalse(decodedLow.hasLocationPermission)
        assertFalse(decodedLow.hasCompass)
        assertFalse(decodedLow.isDeviceAdminActive)
        assertFalse(decodedLow.peerTrustsUs)
        assertFalse(decodedLow.autoShareEnabled)

        aliceCipher.close()
        bobCipher.close()
    }
}
