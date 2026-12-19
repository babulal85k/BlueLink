package com.bluelink.voice.audio

import com.bluelink.voice.common.Constants
import io.github.jaredmdobson.OpusApplication
import io.github.jaredmdobson.OpusDecoder
import io.github.jaredmdobson.OpusEncoder
import io.github.jaredmdobson.OpusSignal

class OpusCodec(
    private val sampleRate: Int = Constants.AUDIO_SAMPLE_RATE,
    private val channels: Int = Constants.AUDIO_CHANNELS,
    private val frameSize: Int = Constants.AUDIO_FRAME_SAMPLES
) {
    private var encoder: OpusEncoder? = null
    private var decoder: OpusDecoder? = null

    init {
        try {
            val enc = OpusEncoder(sampleRate, channels, OpusApplication.OPUS_APPLICATION_VOIP)
            enc.bitrate = Constants.OPUS_BITRATE
            enc.complexity = Constants.OPUS_COMPLEXITY
            enc.signalType = OpusSignal.OPUS_SIGNAL_VOICE
            encoder = enc

            val dec = OpusDecoder(sampleRate, channels)
            decoder = dec
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    /**
     * Encodes 16-bit PCM [pcmShorts] (must contain [frameSize] samples) into an Opus frame.
     * Returns the encoded byte array, or null if encoding failed.
     */
    @Synchronized
    fun encode(pcmShorts: ShortArray): ByteArray? {
        val enc = encoder ?: return null
        return try {
            val outBuffer = ByteArray(Constants.AUDIO_FRAME_BYTES)
            val bytesEncoded = enc.encode(pcmShorts, 0, frameSize, outBuffer, 0, outBuffer.size)
            if (bytesEncoded > 0) {
                outBuffer.copyOf(bytesEncoded)
            } else {
                null
            }
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    /**
     * Decodes an Opus frame into 16-bit PCM shorts.
     * If [opusData] is null or empty, performs Packet Loss Concealment (PLC).
     * Returns a [ShortArray] containing [frameSize] samples, or null if decoding failed.
     */
    @Synchronized
    fun decode(opusData: ByteArray?): ShortArray? {
        val dec = decoder ?: return null
        return try {
            val outPcm = ShortArray(frameSize)
            val samplesDecoded = if (opusData != null && opusData.isNotEmpty()) {
                dec.decode(opusData, 0, opusData.size, outPcm, 0, frameSize, false)
            } else {
                // Packet loss concealment
                dec.decode(null, 0, 0, outPcm, 0, frameSize, true)
            }
            if (samplesDecoded > 0) {
                outPcm
            } else {
                null
            }
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    @Synchronized
    fun reset() {
        try {
            encoder?.resetState()
            decoder?.resetState()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}
