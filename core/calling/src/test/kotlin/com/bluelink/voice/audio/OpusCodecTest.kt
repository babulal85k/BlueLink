package com.bluelink.voice.audio

import com.bluelink.voice.common.Constants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sin

class OpusCodecTest {

    @Test
    fun testOpusEncodeAndDecodeRoundtrip() {
        val codec = OpusCodec()

        // Generate 20ms of 440Hz sine wave PCM samples (320 samples at 16kHz)
        val pcm = ShortArray(Constants.AUDIO_FRAME_SAMPLES)
        val frequency = 440.0
        for (i in pcm.indices) {
            val angle = 2.0 * Math.PI * frequency * i / Constants.AUDIO_SAMPLE_RATE
            pcm[i] = (sin(angle) * 16000.0).toInt().toShort()
        }

        // Encode
        val encodedOpus = codec.encode(pcm)
        assertNotNull("Encoded Opus frame should not be null", encodedOpus)
        assertTrue("Encoded frame size should be > 0", (encodedOpus?.size ?: 0) > 0)
        assertTrue(
            "Encoded frame should be compact (got ${encodedOpus?.size} bytes, expected < 150)",
            (encodedOpus?.size ?: 0) < 150
        )

        // Decode
        val decodedPcm = codec.decode(encodedOpus)
        assertNotNull("Decoded PCM should not be null", decodedPcm)
        assertEquals("Decoded PCM must have exactly 320 samples", Constants.AUDIO_FRAME_SAMPLES, decodedPcm?.size)

        // Verify audio content is non-silent
        var maxAmplitude = 0
        for (sample in decodedPcm!!) {
            val abs = Math.abs(sample.toInt())
            if (abs > maxAmplitude) {
                maxAmplitude = abs
            }
        }
        assertTrue("Decoded audio should retain non-trivial amplitude (got $maxAmplitude)", maxAmplitude > 1000)
    }

    @Test
    fun testPacketLossConcealment() {
        val codec = OpusCodec()

        // Decode null / packet loss
        val plcPcm = codec.decode(null)
        assertNotNull("PLC should produce concealment audio samples", plcPcm)
        assertEquals(Constants.AUDIO_FRAME_SAMPLES, plcPcm?.size)
    }
}
