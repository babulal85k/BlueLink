package com.bluelink.voice.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.util.Log
import com.bluelink.voice.common.Constants
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

class AudioRecorder(
    private val onFrameCaptured: (ShortArray, Float) -> Unit
) {
    private val TAG = "AudioRecorder"
    private var audioRecord: AudioRecord? = null
    private var echoCanceler: AcousticEchoCanceler? = null
    private var noiseSuppressor: NoiseSuppressor? = null
    private var gainControl: AutomaticGainControl? = null

    private val isRecording = AtomicBoolean(false)
    private var recordingThread: Thread? = null

    var isMuted: Boolean = false

    @SuppressLint("MissingPermission")
    fun start() {
        if (isRecording.get()) return

        val minBufSize = AudioRecord.getMinBufferSize(
            Constants.AUDIO_SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        val bufferSize = maxOf(minBufSize, Constants.AUDIO_FRAME_BYTES * 4)

        try {
            val record = AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                Constants.AUDIO_SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize
            )

            if (record.state != AudioRecord.STATE_INITIALIZED) {
                Log.e(TAG, "AudioRecord initialization failed")
                record.release()
                return
            }

            // Enable hardware audio effects if supported by device
            val sessionId = record.audioSessionId
            if (AcousticEchoCanceler.isAvailable()) {
                echoCanceler = AcousticEchoCanceler.create(sessionId)?.apply {
                    enabled = true
                }
            }
            if (NoiseSuppressor.isAvailable()) {
                noiseSuppressor = NoiseSuppressor.create(sessionId)?.apply {
                    enabled = true
                }
            }
            if (AutomaticGainControl.isAvailable()) {
                gainControl = AutomaticGainControl.create(sessionId)?.apply {
                    enabled = true
                }
            }

            audioRecord = record
            record.startRecording()
            isRecording.set(true)

            recordingThread = Thread({
                captureLoop()
            }, "AudioCaptureThread").apply {
                priority = Thread.MAX_PRIORITY
                start()
            }
            Log.d(TAG, "Audio recording started")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start AudioRecord", e)
            stop()
        }
    }

    private fun captureLoop() {
        val record = audioRecord ?: return
        val frameSize = Constants.AUDIO_FRAME_SAMPLES
        val buffer = ShortArray(frameSize)

        while (isRecording.get()) {
            var totalRead = 0
            while (totalRead < frameSize && isRecording.get()) {
                val read = record.read(buffer, totalRead, frameSize - totalRead)
                if (read > 0) {
                    totalRead += read
                } else {
                    if (read == AudioRecord.ERROR_INVALID_OPERATION || read == AudioRecord.ERROR_BAD_VALUE) {
                        Log.e(TAG, "AudioRecord read error: $read")
                        break
                    }
                }
            }

            if (totalRead == frameSize) {
                val captured = buffer.copyOf()
                val rms = calculateRms(captured)
                if (isMuted) {
                    // Send muted silence frame
                    captured.fill(0)
                    onFrameCaptured(captured, 0f)
                } else {
                    onFrameCaptured(captured, rms)
                }
            }
        }
    }

    private fun calculateRms(samples: ShortArray): Float {
        var sum = 0.0
        for (s in samples) {
            sum += (s * s).toDouble()
        }
        val rms = sqrt(sum / samples.size)
        // Normalize 0..32767 to 0f..1f (logarithmic perception)
        return (rms / 32767.0).toFloat().coerceIn(0f, 1f)
    }

    fun stop() {
        isRecording.set(false)
        val thread = recordingThread
        recordingThread = null
        thread?.interrupt()
        try {
            thread?.join(150)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }

        try {
            audioRecord?.apply {
                if (recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    stop()
                }
                release()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error releasing AudioRecord", e)
        }
        audioRecord = null

        try {
            echoCanceler?.release()
            noiseSuppressor?.release()
            gainControl?.release()
        } catch (e: Exception) {
            Log.e(TAG, "Error releasing audio effects", e)
        }
        echoCanceler = null
        noiseSuppressor = null
        gainControl = null

        Log.d(TAG, "Audio recording stopped")
    }
}
