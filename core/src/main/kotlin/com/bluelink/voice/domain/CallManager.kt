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
import com.bluelink.voice.location.LocationExchange
import com.bluelink.voice.security.ActiveSecureSessionState
import com.bluelink.voice.security.AuthorizedDeviceStorage
import com.bluelink.voice.security.DeviceIdentity
import com.bluelink.voice.security.VerificationFingerprint
import com.bluelink.voice.service.IncomingCallNotifier
import com.bluelink.voice.service.VoiceCallService
import com.bluelink.voice.video.AssembledVideoFrame
import com.bluelink.voice.video.VideoFrameAssembler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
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

    private val _activeSecureSession = MutableStateFlow(ActiveSecureSessionState())
    val activeSecureSession: StateFlow<ActiveSecureSessionState> = _activeSecureSession.asStateFlow()

    @Volatile
    private var attachedLocationExchange: LocationExchange? = null
    private var locationExchangeSyncJobs: List<Job> = emptyList()

    private val _callStatistics = MutableStateFlow(CallStatistics())
    val callStatistics: StateFlow<CallStatistics> = _callStatistics.asStateFlow()

    private val _incomingVideoFrames = MutableSharedFlow<AssembledVideoFrame>(
        extraBufferCapacity = 2,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val incomingVideoFrames: SharedFlow<AssembledVideoFrame> = _incomingVideoFrames.asSharedFlow()

    private val opusCodec = OpusCodec()
    private val audioRouteManager = AudioRouteManager(context)
    private val videoAssembler = VideoFrameAssembler()

    private val sequenceNumber = AtomicInteger(0)
    private val videoFrameSequence = AtomicInteger(0)
    private val isSendingVideoFrame = AtomicBoolean(false)
    private var videoFpsCounter = 0
    private var videoFpsWindowStartMs = 0L
    private var timerJob: Job? = null

    private var audioRecorder: AudioRecorder? = null
    private var audioPlayer: AudioPlayer? = null

    init {
        com.bluelink.voice.bluetooth.BluetoothController.serverServiceStarter = { ctx ->
            com.bluelink.voice.service.BluetoothServerService.startIfAllowed(ctx)
        }
        bluetoothController.setAuthorizedAddressesProvider {
            authorizedStorage.authorizedDevices.value
                .filter { it.isVerified }
                .map { it.address }
                .toSet()
        }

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
                    }
                    is BluetoothConnectionState.Disconnected -> {
                        callController.onBluetoothDisconnected()
                        if (attachedLocationExchange == null) {
                            _activeFingerprint.value = null
                            _isDeviceVerified.value = false
                            _activeSecureSession.value = ActiveSecureSessionState()
                        }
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

    /**
     * Connects [CallManager] to the single ECDH P-256 + 6-digit SAS verification engine owned by
     * [LocationExchange] so Call, Find, Chat, Settings, and Security tabs all share one source of truth.
     */
    @Synchronized
    fun attachLocationExchange(locationExchange: LocationExchange) {
        if (attachedLocationExchange === locationExchange) return
        locationExchangeSyncJobs.forEach { it.cancel() }
        attachedLocationExchange = locationExchange
        locationExchangeSyncJobs = listOf(
            scope.launch {
                locationExchange.activeSessionState.collect { session ->
                    _activeSecureSession.value = session
                }
            },
            scope.launch {
                locationExchange.verificationFingerprint.collect { fp ->
                    _activeFingerprint.value = fp
                }
            },
            scope.launch {
                locationExchange.isPeerAuthorized.collect { verified ->
                    _isDeviceVerified.value = verified
                }
            }
        )
    }

    fun approveDeviceVerification(device: BluetoothDeviceModel): Boolean {
        return attachedLocationExchange?.approveCurrentPeer(device) ?: false
    }

    fun rejectDeviceVerification(
        reason: String = "6-digit SAS codes did not match. Device was not trusted."
    ): Boolean {
        return attachedLocationExchange?.rejectCurrentPeerSas(reason) ?: false
    }

    fun revokeDeviceTrust(address: String) {
        val exchange = attachedLocationExchange
        if (exchange != null) {
            exchange.revokeDeviceTrust(address)
        } else {
            authorizedStorage.revokeDevice(address)
        }
    }

    private fun handleIncomingProtocolMessage(message: ProtocolMessage) {
        when (message) {
            is ProtocolMessage.CallRequest -> {
                handleIncomingCallRequest(message.callerName, isVideo = false)
            }
            is ProtocolMessage.VideoCallRequest -> {
                handleIncomingCallRequest(message.callerName, isVideo = true)
            }
            is ProtocolMessage.CallAccept -> {
                val current = _callState.value
                if (current is CallState.Outgoing) {
                    Log.i(TAG, "Call accepted by ${current.device.name} (video=${current.isVideoCall})")
                    callController.onCallAcceptedByRemote(_callMode.value)
                    startActiveCall(current.device, isVideo = current.isVideoCall)
                }
            }
            is ProtocolMessage.VideoCallToggle -> {
                val current = _callState.value
                if (current is CallState.InCall) {
                    _callState.value = current.copy(
                        isRemoteVideoEnabled = message.enabled,
                        isVideoCall = current.isLocalVideoEnabled || message.enabled
                    )
                    if (!message.enabled) {
                        videoAssembler.reset()
                        _callStatistics.update { it.copy(remoteVideoFps = 0) }
                    }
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
            is ProtocolMessage.VideoFrame -> {
                if (_callState.value is CallState.InCall) {
                    handleIncomingVideoFrame(message)
                }
            }
            is ProtocolMessage.Hello,
            is ProtocolMessage.Heartbeat,
            is ProtocolMessage.AuthChallenge,
            is ProtocolMessage.AuthResponse,
            is ProtocolMessage.SessionReady,
            is ProtocolMessage.LocationShareRequest,
            is ProtocolMessage.LocationShareAccept,
            is ProtocolMessage.LocationShareStop,
            is ProtocolMessage.LocationUpdate,
            is ProtocolMessage.LocationRequestRefresh,
            is ProtocolMessage.FindBleToken,
            is ProtocolMessage.FindDeviceInfo,
            is ProtocolMessage.FindRingAlert,
            is ProtocolMessage.ChatText,
            is ProtocolMessage.ChatMediaMeta,
            is ProtocolMessage.ChatMediaChunk,
            is ProtocolMessage.ChatMediaAck,
            is ProtocolMessage.ProGroupPacket,
            is ProtocolMessage.ProWearSync -> {
                // Handled by connection, Find LocationExchange, ChatRepository, or Pro Group/Wear modules
            }
        }
    }

    private fun handleIncomingCallRequest(callerName: String, isVideo: Boolean) {
        val current = _callState.value
        val conn = bluetoothController.connectionState.value
        val device = if (conn is BluetoothConnectionState.Connected) {
            conn.device
        } else {
            BluetoothDeviceModel(name = callerName, address = "Unknown")
        }

        if (current is CallState.Idle) {
            Log.i(TAG, "Incoming ${if (isVideo) "video" else "voice"} call request from $callerName")
            _callState.value = CallState.Incoming(device, isVideoCall = isVideo)
            callController.onIncomingCall(device, _callMode.value)
            IncomingCallNotifier.showIncomingCall(context, device, isVideoCall = isVideo)
        } else {
            Log.w(TAG, "Busy, rejecting call from $callerName")
            bluetoothController.sendMessage(ProtocolMessage.CallReject("User Busy"))
        }
    }

    fun initiateCall(device: BluetoothDeviceModel, mode: CallMode = _callMode.value) {
        initiateCallInternal(device, mode, isVideo = false)
    }

    fun initiateVideoCall(device: BluetoothDeviceModel, mode: CallMode = CallMode.FULL_DUPLEX) {
        initiateCallInternal(device, mode, isVideo = true)
    }

    private fun initiateCallInternal(
        device: BluetoothDeviceModel,
        mode: CallMode,
        isVideo: Boolean
    ) {
        if (_callState.value !is CallState.Idle) {
            Log.w(TAG, "Cannot initiate call: current state is ${_callState.value}")
            return
        }

        _callMode.value = mode
        val conn = bluetoothController.connectionState.value
        if (conn !is BluetoothConnectionState.Connected || conn.device.address != device.address) {
            // Need to connect first
            bluetoothController.connectToDevice(device)
            _callState.value = CallState.Outgoing(device, isVideoCall = isVideo)
            callController.startOutgoingCall(device, mode)

            // Wait for connection in background then send CallRequest / VideoCallRequest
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
                        val reqMsg = if (isVideo) {
                            ProtocolMessage.VideoCallRequest(localName)
                        } else {
                            ProtocolMessage.CallRequest(localName)
                        }
                        bluetoothController.sendMessage(reqMsg)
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
            _callState.value = CallState.Outgoing(device, isVideoCall = isVideo)
            callController.startOutgoingCall(device, mode)
            val localName = try {
                bluetoothController.bluetoothAdapter?.name ?: "BlueLink"
            } catch (_: SecurityException) {
                "BlueLink"
            }
            val reqMsg = if (isVideo) {
                ProtocolMessage.VideoCallRequest(localName)
            } else {
                ProtocolMessage.CallRequest(localName)
            }
            bluetoothController.sendMessage(reqMsg)
        }
    }

    fun acceptIncomingCall() {
        val current = _callState.value
        if (current !is CallState.Incoming) return

        Log.i(TAG, "Accepting incoming ${if (current.isVideoCall) "video" else "voice"} call from ${current.device.name}")
        IncomingCallNotifier.cancelIncomingCall(context)
        callController.acceptCall()
        bluetoothController.sendMessage(ProtocolMessage.CallAccept)
        startActiveCall(current.device, isVideo = current.isVideoCall)
    }

    fun rejectIncomingCall(reason: String = "Declined") {
        val current = _callState.value
        if (current !is CallState.Incoming) return

        Log.i(TAG, "Rejecting incoming call from ${current.device.name}")
        IncomingCallNotifier.cancelIncomingCall(context)
        callController.rejectCall()
        bluetoothController.sendMessage(ProtocolMessage.CallReject(reason))
        _callState.value = CallState.Ended(reason)
        scheduleResetToIdle()
    }

    fun endCall(reason: String = "Hung up") {
        IncomingCallNotifier.cancelIncomingCall(context)
        bluetoothController.sendMessage(ProtocolMessage.CallEnd(reason))
        callController.endCall()
        endCallInternal(reason)
    }

    private fun endCallInternal(reason: String) {
        IncomingCallNotifier.cancelIncomingCall(context)
        val previousState = _callState.value
        if (previousState is CallState.Idle) return

        Log.i(TAG, "Ending call: $reason")
        stopAudioEngines()
        stopForegroundService()
        _callState.value = CallState.Ended(reason)
        scheduleResetToIdle()
    }

    private fun startActiveCall(device: BluetoothDeviceModel, isVideo: Boolean = false) {
        sequenceNumber.set(0)
        videoFrameSequence.set(0)
        videoAssembler.reset()
        videoFpsCounter = 0
        videoFpsWindowStartMs = System.currentTimeMillis()
        _callStatistics.value = CallStatistics()
        _callState.value = CallState.InCall(
            device = device,
            startTimeMs = System.currentTimeMillis(),
            isMuted = false,
            isSpeakerOn = true,
            isVideoCall = isVideo,
            isLocalVideoEnabled = isVideo,
            isRemoteVideoEnabled = isVideo,
            isFrontCamera = true
        )
        callController.onNegotiationComplete(device, _callMode.value)

        startForegroundService(device.name, isVideo = isVideo)
        audioRouteManager.initializeCallAudio()
        startAudioEngines()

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

    private fun handleIncomingVideoFrame(message: ProtocolMessage.VideoFrame) {
        val current = _callState.value
        if (current is CallState.InCall && !current.isRemoteVideoEnabled) {
            _callState.value = current.copy(isRemoteVideoEnabled = true, isVideoCall = true)
        }
        _callStatistics.update {
            it.copy(
                bytesReceived = it.bytesReceived + message.frameData.size +
                    ProtocolMessage.HEADER_SIZE + ProtocolMessage.VIDEO_FRAME_HEADER_SIZE
            )
        }
        val assembled = videoAssembler.onChunk(message) ?: return
        _incomingVideoFrames.tryEmit(assembled)

        videoFpsCounter++
        val now = System.currentTimeMillis()
        val elapsed = now - videoFpsWindowStartMs
        if (elapsed >= 1000L) {
            val fps = ((videoFpsCounter * 1000L) / elapsed.coerceAtLeast(1L)).toInt()
            videoFpsCounter = 0
            videoFpsWindowStartMs = now
            _callStatistics.update {
                it.copy(
                    videoFramesReceived = it.videoFramesReceived + 1,
                    remoteVideoFps = fps
                )
            }
        } else {
            _callStatistics.update {
                it.copy(videoFramesReceived = it.videoFramesReceived + 1)
            }
        }
    }

    fun isVideoBackpressured(): Boolean {
        val current = _callState.value
        if (current !is CallState.InCall || !current.isLocalVideoEnabled) return true
        return bluetoothController.isVideoBackpressured()
    }

    fun sendVideoFrame(
        width: Int,
        height: Int,
        rotationDegrees: Int,
        encodedBytes: ByteArray
    ): Boolean {
        val current = _callState.value
        if (current !is CallState.InCall || !current.isLocalVideoEnabled) return false
        if (encodedBytes.isEmpty() || encodedBytes.size > MAX_VIDEO_FRAME_BYTES) return false
        if (bluetoothController.isVideoBackpressured()) return false
        if (!isSendingVideoFrame.compareAndSet(false, true)) return false

        return try {
            val chunkSize = ProtocolMessage.MAX_VIDEO_CHUNK_BYTES
            val totalChunks = (encodedBytes.size + chunkSize - 1) / chunkSize
            if (totalChunks > ProtocolMessage.MAX_VIDEO_CHUNKS) return false
            val frameId = videoFrameSequence.getAndIncrement()

            val chunks = if (totalChunks == 1) {
                listOf(
                    ProtocolMessage.VideoFrame(
                        frameId = frameId,
                        chunkIndex = 0,
                        totalChunks = 1,
                        width = width,
                        height = height,
                        rotationDegrees = rotationDegrees,
                        frameData = encodedBytes
                    )
                )
            } else {
                List(totalChunks) { idx ->
                    val start = idx * chunkSize
                    val end = minOf(start + chunkSize, encodedBytes.size)
                    ProtocolMessage.VideoFrame(
                        frameId = frameId,
                        chunkIndex = idx,
                        totalChunks = totalChunks,
                        width = width,
                        height = height,
                        rotationDegrees = rotationDegrees,
                        frameData = encodedBytes.copyOfRange(start, end)
                    )
                }
            }

            if (!bluetoothController.sendVideoFrameChunks(chunks)) {
                return false
            }

            val bytesTotal = encodedBytes.size.toLong() +
                totalChunks.toLong() * (ProtocolMessage.HEADER_SIZE + ProtocolMessage.VIDEO_FRAME_HEADER_SIZE)

            _callStatistics.update {
                it.copy(
                    videoFramesSent = it.videoFramesSent + 1,
                    bytesSent = it.bytesSent + bytesTotal
                )
            }
            true
        } finally {
            isSendingVideoFrame.set(false)
        }
    }

    fun setLocalVideoEnabled(enabled: Boolean): Boolean {
        val current = _callState.value
        if (current !is CallState.InCall) return false
        _callState.value = current.copy(
            isLocalVideoEnabled = enabled,
            isVideoCall = enabled || current.isRemoteVideoEnabled
        )
        bluetoothController.sendMessage(ProtocolMessage.VideoCallToggle(enabled))
        return true
    }

    fun toggleCameraFacing() {
        val current = _callState.value
        if (current !is CallState.InCall) return
        _callState.value = current.copy(isFrontCamera = !current.isFrontCamera)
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
        videoAssembler.reset()
    }

    private fun startForegroundService(remoteDeviceName: String, isVideo: Boolean = false) {
        if (!com.bluelink.voice.permissions.PermissionManager.hasAudioPermission(context) &&
            !com.bluelink.voice.permissions.PermissionManager.hasBluetoothPermissions(context)
        ) {
            Log.w(TAG, "Skipping VoiceCallService FGS start: required permissions not granted")
            return
        }
        try {
            val intent = Intent(context, VoiceCallService::class.java).apply {
                action = VoiceCallService.ACTION_START_CALL
                putExtra(VoiceCallService.EXTRA_DEVICE_NAME, remoteDeviceName)
                putExtra(VoiceCallService.EXTRA_IS_VIDEO_CALL, isVideo)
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
            context.stopService(Intent(context, VoiceCallService::class.java))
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
        IncomingCallNotifier.cancelIncomingCall(context)
        stopAudioEngines()
        stopForegroundService()
        _callState.value = CallState.Idle
    }

    companion object {
        const val MAX_VIDEO_FRAME_BYTES =
            ProtocolMessage.MAX_VIDEO_CHUNK_BYTES * ProtocolMessage.MAX_VIDEO_CHUNKS
    }
}
