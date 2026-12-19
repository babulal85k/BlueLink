package com.bluelink.voice.ui.viewmodel

import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.bluelink.voice.bluetooth.AutoConnectSettings
import com.bluelink.voice.calling.CallMode
import com.bluelink.voice.common.BlueLinkAppProvider
import com.bluelink.voice.calling.PttState
import com.bluelink.voice.common.BluetoothConnectionState
import com.bluelink.voice.common.BluetoothDeviceModel
import com.bluelink.voice.common.CallState
import com.bluelink.voice.common.CallStatistics
import com.bluelink.voice.common.OnboardingPreferences
import com.bluelink.voice.data.BluetoothDeviceRepository
import com.bluelink.voice.domain.CallManager
import com.bluelink.voice.permissions.PermissionManager
import com.bluelink.voice.security.ActiveSecureSessionState
import com.bluelink.voice.security.AuthorizedDevice
import com.bluelink.voice.security.SecurityDashboardSummary
import com.bluelink.voice.security.VerificationFingerprint
import com.bluelink.voice.security.buildSecurityDashboardSummary
import com.bluelink.voice.service.BluetoothServerService
import com.bluelink.voice.video.AssembledVideoFrame
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class VoiceCallViewModel(
    private val repository: BluetoothDeviceRepository,
    private val callManager: CallManager,
    private val onboardingPreferences: OnboardingPreferences? = null
) : ViewModel() {

    val isBluetoothEnabled: StateFlow<Boolean> = repository.isBluetoothEnabled
    val isDiscovering: StateFlow<Boolean> = repository.isDiscovering
    val pairedDevices: StateFlow<List<BluetoothDeviceModel>> = repository.pairedDevices
    val discoveredDevices: StateFlow<List<BluetoothDeviceModel>> = repository.discoveredDevices
    val connectionState: StateFlow<BluetoothConnectionState> = repository.connectionState
    val autoConnectSettings: StateFlow<AutoConnectSettings> = repository.autoConnectSettings
    val hasCompletedOnboarding: StateFlow<Boolean> =
        onboardingPreferences?.hasCompletedOnboarding ?: MutableStateFlow(true)

    val callState: StateFlow<CallState> = callManager.callState
    val callMode: StateFlow<CallMode> = callManager.callMode
    val pttState: StateFlow<PttState> = callManager.pttController.pttState
    val callStatistics: StateFlow<CallStatistics> = callManager.callStatistics
    val incomingVideoFrames: SharedFlow<AssembledVideoFrame> = callManager.incomingVideoFrames

    val activeFingerprint: StateFlow<VerificationFingerprint?> = callManager.activeFingerprint
    val isDeviceVerified: StateFlow<Boolean> = callManager.isDeviceVerified
    val authorizedDevices: StateFlow<List<AuthorizedDevice>> = callManager.authorizedStorage.authorizedDevices
    val activeSecureSession: StateFlow<ActiveSecureSessionState> = callManager.activeSecureSession

    val securityDashboard: StateFlow<SecurityDashboardSummary> = combine(
        authorizedDevices,
        pairedDevices,
        activeSecureSession
    ) { verified, paired, session ->
        buildSecurityDashboardSummary(
            verifiedDevices = verified,
            pairedDevices = paired,
            activeSession = session
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SecurityDashboardSummary()
    )

    private val _userMessage = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val userMessage: SharedFlow<String> = _userMessage.asSharedFlow()

    private val _hasPermissions = MutableStateFlow(false)
    val hasPermissions: StateFlow<Boolean> = _hasPermissions.asStateFlow()

    private val _canUseFullScreenIntent = MutableStateFlow(true)
    val canUseFullScreenIntent: StateFlow<Boolean> = _canUseFullScreenIntent.asStateFlow()

    init {
        viewModelScope.launch {
            repository.errorMessage.collect { msg ->
                _userMessage.emit(msg)
            }
        }
    }

    fun updatePermissionStatus(context: Context) {
        val granted = PermissionManager.hasAllPermissions(context)
        _hasPermissions.value = granted
        _canUseFullScreenIntent.value = PermissionManager.canUseFullScreenIntent(context)
        if (PermissionManager.hasBluetoothPermissions(context)) {
            repository.refreshPairedDevices()
            repository.startServer()
            BluetoothServerService.startIfAllowed(context)
            repository.triggerAutoConnect(clearCooldown = false)
        }
    }

    fun startDiscovery() {
        repository.startDiscovery()
    }

    fun stopDiscovery() {
        repository.stopDiscovery()
    }

    fun refreshPairedDevices() {
        repository.refreshPairedDevices()
    }

    fun requestDiscoverable(activity: Activity, durationSeconds: Int = 300) {
        val discoverableIntent = Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).apply {
            putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, durationSeconds)
        }
        try {
            activity.startActivity(discoverableIntent)
        } catch (e: Exception) {
            viewModelScope.launch {
                _userMessage.emit("Unable to make device discoverable: ${e.message ?: "Permission or hardware error"}")
            }
        }
    }

    fun pairDevice(device: BluetoothDeviceModel) {
        val initiated = repository.pairDevice(device)
        if (initiated) {
            viewModelScope.launch {
                _userMessage.emit("Pairing request sent to ${device.name}")
            }
        }
    }

    fun connectDevice(device: BluetoothDeviceModel) {
        repository.connect(device)
    }

    fun disconnectDevice() {
        repository.disconnect()
    }

    fun startCall(device: BluetoothDeviceModel, mode: CallMode = callMode.value) {
        callManager.initiateCall(device, mode)
    }

    fun startVideoCall(device: BluetoothDeviceModel) {
        callManager.initiateVideoCall(device, CallMode.FULL_DUPLEX)
    }

    fun setLocalVideoEnabled(enabled: Boolean) {
        callManager.setLocalVideoEnabled(enabled)
    }

    fun toggleLocalVideo() {
        val current = callState.value as? CallState.InCall ?: return
        callManager.setLocalVideoEnabled(!current.isLocalVideoEnabled)
    }

    fun toggleCameraFacing() {
        callManager.toggleCameraFacing()
    }

    fun isVideoBackpressured(): Boolean {
        return callManager.isVideoBackpressured()
    }

    fun sendVideoFrame(width: Int, height: Int, rotationDegrees: Int, encodedBytes: ByteArray): Boolean {
        return callManager.sendVideoFrame(width, height, rotationDegrees, encodedBytes)
    }

    fun acceptCall() {
        callManager.acceptIncomingCall()
    }

    fun rejectCall() {
        callManager.rejectIncomingCall()
    }

    fun endCall() {
        callManager.endCall()
    }

    fun toggleMute() {
        callManager.toggleMute()
    }

    fun toggleSpeaker() {
        callManager.toggleSpeaker()
    }

    fun setCallMode(mode: CallMode) {
        callManager.setCallMode(mode)
    }

    fun startPttTalking() {
        callManager.startPttTalking()
    }

    fun stopPttTalking() {
        callManager.stopPttTalking()
    }

    fun approveDeviceVerification(device: BluetoothDeviceModel) {
        val verified = callManager.approveDeviceVerification(device)
        viewModelScope.launch {
            if (verified) {
                _userMessage.emit("${device.name} verified and added to Verified Contacts")
            } else {
                _userMessage.emit("Waiting for encrypted ECDH P-256 handshake before confirming SAS")
            }
        }
    }

    fun rejectDeviceVerification() {
        val rejected = callManager.rejectDeviceVerification()
        if (rejected) {
            viewModelScope.launch {
                _userMessage.emit("SAS verification rejected — peer was NOT trusted")
            }
        }
    }

    fun revokeAuthorizedDevice(address: String) {
        callManager.revokeDeviceTrust(address)
        viewModelScope.launch {
            _userMessage.emit("Trust revoked. Fresh 6-digit SAS verification will be required.")
        }
    }

    fun setAutoConnectEnabled(enabled: Boolean) {
        repository.setAutoConnectEnabled(enabled)
    }

    fun setDeviceAutoConnectEnabled(address: String, enabled: Boolean) {
        repository.setDeviceAutoConnectEnabled(address, enabled)
    }

    fun setAutoReconnectEnabled(enabled: Boolean) {
        repository.setAutoReconnectEnabled(enabled)
    }

    fun completeOnboarding() {
        onboardingPreferences?.markCompleted()
    }

    fun replayOnboarding() {
        onboardingPreferences?.reset()
    }
}

class VoiceCallViewModelFactory(
    private val app: BlueLinkAppProvider
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(VoiceCallViewModel::class.java)) {
            val repo = BluetoothDeviceRepository(app.bluetoothController)
            @Suppress("UNCHECKED_CAST")
            return VoiceCallViewModel(repo, app.callManager, app.onboardingPreferences) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
