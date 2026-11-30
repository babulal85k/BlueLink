package com.bluelink.voice.domain

import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.bluelink.voice.audio.AudioPlayer
import com.bluelink.voice.audio.AudioRecorder
import com.bluelink.voice.audio.AudioRouteManager
import com.bluelink.voice.audio.OpusCodec
import com.bluelink.voice.bluetooth.BluetoothController
import com.bluelink.voice.bluetooth.ProtocolMessage
import com.bluelink.voice.calling.CallController
import com.bluelink.voice.calling.CallMode
import com.bluelink.voice.calling.CallSessionState
import com.bluelink.voice.calling.PttState
import com.bluelink.voice.calling.PushToTalkController
import com.bluelink.voice.common.BluetoothConnectionState
import com.bluelink.voice.common.BluetoothDeviceModel
import com.bluelink.voice.common.CallState
import com.bluelink.voice.common.CallStatistics
import com.bluelink.voice.security.AuthorizedDeviceStorage
import com.bluelink.voice.security.DeviceIdentity
import com.bluelink.voice.security.VerificationFingerprint
import com.bluelink.voice.service.VoiceCallService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicInteger

class CallManager(
    private val context: Context,
    val bluetoothController: BluetoothController
) {
    private val TAG = "CallManager"
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private val _callState = MutableStateFlow<CallState>(CallState.Idle)
    val callState: StateFlow<CallState> = _callState.asStateFlow()

    private val _callMode = MutableStateFlow(CallMode.FULL_DUPLEX)
    val callMode: StateFlow<CallMode> = _callMode.asStateFlow()

    val pttController = PushToTalkController { null }
    val callController = CallController({ null }, pttController)

    val deviceIdentity = DeviceIdentity.getInstance(context)
    val authorizedStorage = AuthorizedDeviceStorage(context)

    private val _activeFingerprint = MutableStateFlow<VerificationFingerprint?>(null)
    val activeFingerprint: StateFlow<VerificationFingerprint?> = _activeFingerprint.asStateFlow()

    private val _isDeviceVerified = MutableStateFlow(false)
    val isDeviceVerified: StateFlow<Boolean> = _isDeviceVerified.asStateFlow()

    private val _callStatistics = MutableStateFlow(CallStatistics())
    val callStatistics: StateFlow<CallStatistics> = _callStatistics.asStateFlow()

    private val opusCodec = OpusCodec()
    private val audioRouteManager = AudioRouteManager(context)

    private val sequenceNumber = AtomicInteger(0)
    private var timerJob: Job? = null

    private var audioRecorder: AudioRecorder? = null
    private var audioPlayer: AudioPlayer? = null

    init {
        // Collect incoming Bluetooth messages
        scope.launch {
            bluetoothController.incomingMessages.collect { message ->
                handleIncomingProtocolMessage(message)
            }
        }

        // Listen for Bluetooth connection state changes
        scope.launch {
            bluetoothController.connectionState.collect { connState ->
                when (connState) {
                    is BluetoothConnectionState.Connected -> {
                        callController.onBluetoothConnected(connState.device)
                        checkDeviceVerification(connState.device)
                    }
                    is BluetoothConnectionState.Disconnected -> {
                        callController.onBluetoothDisconnected()
                        val current = _callState.value
                        if (current !is CallState.Idle && current !is CallState.Ended) {
                            endCallInternal("Connection lost")
                        }
                    }
                    else -> {}
                }
            }
        }
    }

    private fun checkDeviceVerification(device: BluetoothDeviceModel) {
        val authDevice = authorizedStorage.getAuthorizedDevice(device.address)
        if (authDevice != null && authDevice.isVerified) {
            _isDeviceVerified.value = true
        } else {
            _isDeviceVerified.value = false
            // Generate verification fingerprint
            val dummyRemotePub = device.address.toByteArray(Charsets.UTF_8)
            val fp = deviceIdentity.computeVerificationFingerprint(dummyRemotePub)
            _activeFingerprint.value = fp
        }
    }

    fun approveDeviceVerification(device: BluetoothDeviceModel) {
        authorizedStorage.saveAuthorizedDevice(
            address = device.address,
            name = device.name,
            publicKeyBytes = device.address.toByteArray(Charsets.UTF_8),
            isVerified = true
        )
        _isDeviceVerified.value = true
    }

    private fun handleIncomingProtocolMessage(message: ProtocolMessage) {
        when (message) {
            is ProtocolMessage.CallRequest -> {
                val current = _callState.value
                val conn = bluetoothController.connectionState.value
                val device = if (conn is BluetoothConnectionState.Connected) {
                    conn.device
                } else {
                    BluetoothDeviceModel(name = message.callerName, address = "Unknown")
                }

                if (current is CallState.Idle) {
                    Log.i(TAG, "Incoming call request from ${message.callerName}")
                    _callState.value = CallState.Incoming(device)
                    callController.onIncomingCall(device, _callMode.value)
                } else {
                    Log.w(TAG, "Busy, rejecting call from ${message.callerName}")
                    bluetoothController.sendMessage(ProtocolMessage.CallReject("User Busy"))
                }
            }
            is ProtocolMessage.CallAccept -> {
                val current = _callState.value
                if (current is CallState.Outgoing) {
                    Log.i(TAG, "Call accepted by ${current.device.name}")
                    callController.onCallAcceptedByRemote(_callMode.value)
                    startActiveCall(current.device)
                }
            }
            is ProtocolMessage.CallReject -> {
                val current = _callState.value
                if (current is CallState.Outgoing) {
                    Log.i(TAG, "Call rejected: ${message.reason}")
                    callController.onCallRejectedByRemote()
                    _callState.value = CallState.Ended("Declined: ${message.reason}")
                    scheduleResetToIdle()
                }
            }
            is ProtocolMessage.CallEnd -> {
                Log.i(TAG, "Remote ended call: ${message.reason}")
                callController.onRemoteCallEnd()
                endCallInternal("Remote ended: ${message.reason}")
            }
            is ProtocolMessage.PttStart -> {
                Log.i(TAG, "Remote PTT talking started")
                pttController.onRemotePttStart()
            }
            is ProtocolMessage.PttStop -> {
                Log.i(TAG, "Remote PTT talking stopped")
                pttController.onRemotePttStop()
            }
            is ProtocolMessage.ModeChange -> {
                val newMode = CallMode.fromId(message.modeId)
                Log.i(TAG, "Mode change from remote: $newMode")
                _callMode.value = newMode
            }
            is ProtocolMessage.AudioFrame -> {
                if (_callState.value is CallState.InCall) {
                    handleAudioFrame(message)
                }
            }
            is ProtocolMessage.Hello,
            is ProtocolMessage.Heartbeat,
            is ProtocolMessage.AuthChallenge,
            is ProtocolMessage.AuthResponse,
            is ProtocolMessage.SessionReady -> {
                // Connection or session control
            }
        }
    }

    fun initiateCall(device: BluetoothDeviceModel, mode: CallMode = _callMode.value) {
        if (_callState.value !is CallState.Idle) {
            Log.w(TAG, "Cannot initiate call: current state is ${_callState.value}")
            return
        }

        _callMode.value = mode
        val conn = bluetoothController.connectionState.value
        if (conn !is BluetoothConnectionState.Connected || conn.device.address != device.address) {
            // Need to connect first
            bluetoothController.connectToDevice(device)
            _callState.value = CallState.Outgoing(device)
            callController.startOutgoingCall(device, mode)

            // Wait for connection in background then send CallRequest
            scope.launch {
                var waitCount = 0
                while (waitCount < 20 && isActive) {
                    delay(500)
                    waitCount++
                    val updatedConn = bluetoothController.connectionState.value
                    if (updatedConn is BluetoothConnectionState.Connected) {
                        val localName = try {
                            bluetoothController.bluetoothAdapter?.name ?: "BlueLink"
                        } catch (_: SecurityException) {
                            "BlueLink"
                        }
                        bluetoothController.sendMessage(ProtocolMessage.CallRequest(localName))
                        break
                    } else if (updatedConn is BluetoothConnectionState.Disconnected) {
                        _callState.value = CallState.Ended("Failed to connect")
                        callController.onBluetoothDisconnected()
                        scheduleResetToIdle()
                        break
                    }
                }
                if (waitCount >= 20) {
                    _callState.value = CallState.Ended("Connection timed out")
                    callController.onBluetoothDisconnected()
                    scheduleResetToIdle()
                }
            }
        } else {
            // Already connected
            _callState.value = CallState.Outgoing(device)
            callController.startOutgoingCall(device, mode)
            val localName = try {
                bluetoothController.bluetoothAdapter?.name ?: "BlueLink"
            } catch (_: SecurityException) {
                "BlueLink"
            }
            bluetoothController.sendMessage(ProtocolMessage.CallRequest(localName))
        }
    }

    fun acceptIncomingCall() {
        val current = _callState.value
        if (current !is CallState.Incoming) return

        Log.i(TAG, "Accepting incoming call from ${current.device.name}")
        callController.acceptCall()
        bluetoothController.sendMessage(ProtocolMessage.CallAccept)
        startActiveCall(current.device)
    }

    fun rejectIncomingCall(reason: String = "Declined") {
        val current = _callState.value
        if (current !is CallState.Incoming) return

        Log.i(TAG, "Rejecting incoming call from ${current.device.name}")
        callController.rejectCall()
        bluetoothController.sendMessage(ProtocolMessage.CallReject(reason))
        _callState.value = CallState.Ended(reason)
        scheduleResetToIdle()
    }

    fun endCall(reason: String = "Hung up") {
        bluetoothController.sendMessage(ProtocolMessage.CallEnd(reason))
        callController.endCall()
        endCallInternal(reason)
    }

    private fun endCallInternal(reason: String) {
        val previousState = _callState.value
        if (previousState is CallState.Idle) return

        Log.i(TAG, "Ending call: $reason")
        stopAudioEngines()
        stopForegroundService()
        _callState.value = CallState.Ended(reason)
        scheduleResetToIdle()
    }

    private fun startActiveCall(device: BluetoothDeviceModel) {
        sequenceNumber.set(0)
        _callStatistics.value = CallStatistics()
        _callState.value = CallState.InCall(
            device = device,
            startTimeMs = System.currentTimeMillis(),
            isMuted = false,
            isSpeakerOn = true
        )
        callController.onNegotiationComplete(device, _callMode.value)

        audioRouteManager.initializeCallAudio()
        startAudioEngines()
        startForegroundService(device.name)

        // Call duration timer
        timerJob?.cancel()
        timerJob = scope.launch {
            val startTime = System.currentTimeMillis()
            while (isActive && _callState.value is CallState.InCall) {
                delay(1000)
                val duration = (System.currentTimeMillis() - startTime) / 1000
                _callStatistics.update { it.copy(callDurationSeconds = duration) }
            }
        }
    }

    private fun startAudioEngines() {
        opusCodec.reset()

        // Setup audio player
        audioPlayer = AudioPlayer(
            onAudioLevelCalculated = { level ->
                _callStatistics.update { it.copy(remoteAudioLevel = level) }
            }
        ).also { it.start() }

        // Setup audio recorder
        audioRecorder = AudioRecorder { pcmFrame, rmsLevel ->
            _callStatistics.update { it.copy(localAudioLevel = rmsLevel) }

            // In Push-To-Talk mode, only transmit when user is holding talk button
            val shouldTransmit = if (_callMode.value == CallMode.PUSH_TO_TALK) {
                pttController.pttState.value == PttState.LOCAL_TALKING
            } else {
                true // Full-Duplex
            }

            if (shouldTransmit) {
                val encodedOpus = opusCodec.encode(pcmFrame)
                if (encodedOpus != null) {
                    val seq = sequenceNumber.getAndIncrement()
                    val audioMsg = ProtocolMessage.AudioFrame(seq, encodedOpus)
                    val sent = bluetoothController.sendMessage(audioMsg)
                    if (sent) {
                        _callStatistics.update {
                            it.copy(
                                packetsSent = it.packetsSent + 1,
                                bytesSent = it.bytesSent + encodedOpus.size + ProtocolMessage.HEADER_SIZE + 4
                            )
                        }
                    }
                }
            }
        }.also { it.start() }
    }

    private fun handleAudioFrame(message: ProtocolMessage.AudioFrame) {
        _callStatistics.update {
            it.copy(
                packetsReceived = it.packetsReceived + 1,
                bytesReceived = it.bytesReceived + message.opusData.size + ProtocolMessage.HEADER_SIZE + 4
            )
        }
        val pcm = opusCodec.decode(message.opusData)
        if (pcm != null) {
            audioPlayer?.enqueuePcm(pcm)
        }
    }

    fun setCallMode(mode: CallMode) {
        _callMode.value = mode
        bluetoothController.sendMessage(ProtocolMessage.ModeChange(mode.id))
    }

    fun startPttTalking(): Boolean {
        if (_callMode.value != CallMode.PUSH_TO_TALK) return false
        if (pttController.startTalking()) {
            bluetoothController.sendMessage(ProtocolMessage.PttStart)
            return true
        }
        return false
    }

    fun stopPttTalking() {
        if (_callMode.value == CallMode.PUSH_TO_TALK) {
            pttController.stopTalking()
            bluetoothController.sendMessage(ProtocolMessage.PttStop)
        }
    }

    fun toggleMute(): Boolean {
        val current = _callState.value
        if (current !is CallState.InCall) return false
        val newMute = !current.isMuted
        audioRecorder?.isMuted = newMute
        _callState.value = current.copy(isMuted = newMute)
        return newMute
    }

    fun toggleSpeaker(): Boolean {
        val current = _callState.value
        if (current !is CallState.InCall) return false
        val newSpeaker = audioRouteManager.toggleSpeakerphone()
        _callState.value = current.copy(isSpeakerOn = newSpeaker)
        return newSpeaker
    }

    private fun stopAudioEngines() {
        timerJob?.cancel()
        timerJob = null

        audioRecorder?.stop()
        audioRecorder = null

        audioPlayer?.stop()
        audioPlayer = null

        audioRouteManager.restoreAudio()
        opusCodec.reset()
        pttController.reset()
    }

    private fun startForegroundService(remoteDeviceName: String) {
        try {
            val intent = Intent(context, VoiceCallService::class.java).apply {
                action = VoiceCallService.ACTION_START_CALL
                putExtra(VoiceCallService.EXTRA_DEVICE_NAME, remoteDeviceName)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error starting VoiceCallService", e)
        }
    }

    private fun stopForegroundService() {
        try {
            val intent = Intent(context, VoiceCallService::class.java).apply {
                action = VoiceCallService.ACTION_STOP_CALL
            }
            context.startService(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping VoiceCallService", e)
        }
    }

    private fun scheduleResetToIdle() {
        scope.launch {
            delay(2500)
            if (_callState.value is CallState.Ended) {
                _callState.value = CallState.Idle
            }
        }
    }

    fun cleanup() {
        stopAudioEngines()
        stopForegroundService()
        _callState.value = CallState.Idle
    }
}
