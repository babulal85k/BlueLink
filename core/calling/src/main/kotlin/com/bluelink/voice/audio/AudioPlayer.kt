package com.bluelink.voice.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import com.bluelink.voice.common.Constants
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

class AudioPlayer(
    private val onAudioLevelCalculated: (Float) -> Unit = {}
) {
    private val TAG = "AudioPlayer"
    private var audioTrack: AudioTrack? = null
    private val isPlaying = AtomicBoolean(false)
    private var playbackThread: Thread? = null

    // Jitter buffer queue (holds up to 10 frames = 200ms)
    private val jitterQueue = LinkedBlockingQueue<ShortArray>(10)

    fun start() {
        if (isPlaying.get()) return

        val minBufSize = AudioTrack.getMinBufferSize(
            Constants.AUDIO_SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        val bufferSize = maxOf(minBufSize, Constants.AUDIO_FRAME_BYTES * 6)

        try {
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(Constants.AUDIO_SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(bufferSize)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()

            if (track.state != AudioTrack.STATE_INITIALIZED) {
                Log.e(TAG, "AudioTrack initialization failed")
                track.release()
                return
            }

            audioTrack = track
            track.play()
            isPlaying.set(true)
            jitterQueue.clear()

            playbackThread = Thread({
                playbackLoop()
            }, "AudioPlaybackThread").apply {
                priority = Thread.MAX_PRIORITY
                start()
            }
            Log.d(TAG, "Audio player started")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start AudioTrack", e)
            stop()
        }
    }

    private fun playbackLoop() {
        val track = audioTrack ?: return
        val silenceFrame = ShortArray(Constants.AUDIO_FRAME_SAMPLES)

        while (isPlaying.get()) {
            val frame = try {
                jitterQueue.poll(20, TimeUnit.MILLISECONDS) ?: silenceFrame
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                break
            }
            if (!isPlaying.get()) break

            val written = try {
                track.write(frame, 0, frame.size)
            } catch (e: IllegalStateException) {
                Log.w(TAG, "AudioTrack write stopped: ${e.message}")
                break
            }
            if (written > 0 && frame !== silenceFrame) {
                val rms = calculateRms(frame)
                onAudioLevelCalculated(rms)
            } else if (frame === silenceFrame) {
                onAudioLevelCalculated(0f)
            }
        }
    }

    /**
     * Enqueues a decoded PCM frame for playback.
     */
    fun enqueuePcm(pcmShorts: ShortArray) {
        if (!isPlaying.get()) return
        // If queue is full, discard oldest frame to prevent unbounded delay
        if (!jitterQueue.offer(pcmShorts)) {
            jitterQueue.poll()
            jitterQueue.offer(pcmShorts)
        }
    }

    private fun calculateRms(samples: ShortArray): Float {
        var sum = 0.0
        for (s in samples) {
            sum += (s * s).toDouble()
        }
        val rms = sqrt(sum / samples.size)
        return (rms / 32767.0).toFloat().coerceIn(0f, 1f)
    }

    fun stop() {
        isPlaying.set(false)
        val thread = playbackThread
        playbackThread = null
        thread?.interrupt()
        try {
            thread?.join(150)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        jitterQueue.clear()

        try {
            audioTrack?.apply {
                if (playState == AudioTrack.PLAYSTATE_PLAYING) {
                    pause()
                    flush()
                    stop()
                }
                release()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error releasing AudioTrack", e)
        }
        audioTrack = null
        Log.d(TAG, "Audio player stopped")
    }
}
