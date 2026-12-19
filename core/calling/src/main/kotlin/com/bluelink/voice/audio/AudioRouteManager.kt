package com.bluelink.voice.audio

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.util.Log

class AudioRouteManager(context: Context) {
    private val TAG = "AudioRouteManager"
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private var previousAudioMode: Int = AudioManager.MODE_NORMAL
    private var previousSpeakerphoneOn: Boolean = false

    var isSpeakerphoneOn: Boolean = true
        private set

    fun initializeCallAudio() {
        try {
            previousAudioMode = audioManager.mode
            previousSpeakerphoneOn = audioManager.isSpeakerphoneOn

            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            setSpeakerphone(true)
        } catch (e: Exception) {
            Log.e(TAG, "Error initializing call audio route", e)
        }
    }

    fun setSpeakerphone(on: Boolean) {
        isSpeakerphoneOn = on
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val devices = audioManager.availableCommunicationDevices
                val targetType = if (on) {
                    AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                } else {
                    AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
                }
                val device = devices.firstOrNull { it.type == targetType }
                    ?: devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET }
                    ?: devices.firstOrNull()

                if (device != null) {
                    val success = audioManager.setCommunicationDevice(device)
                    Log.d(TAG, "setCommunicationDevice(${device.type}) -> $success")
                } else {
                    @Suppress("DEPRECATION")
                    audioManager.isSpeakerphoneOn = on
                }
            } else {
                @Suppress("DEPRECATION")
                audioManager.isSpeakerphoneOn = on
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error setting speakerphone to $on", e)
        }
    }

    fun toggleSpeakerphone(): Boolean {
        setSpeakerphone(!isSpeakerphoneOn)
        return isSpeakerphoneOn
    }

    fun restoreAudio() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                audioManager.clearCommunicationDevice()
            }
            @Suppress("DEPRECATION")
            audioManager.isSpeakerphoneOn = previousSpeakerphoneOn
            audioManager.mode = previousAudioMode
        } catch (e: Exception) {
            Log.e(TAG, "Error restoring audio route", e)
        }
    }
}
