package com.bluelink.voice.find

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.bluelink.voice.calling.CallMode
import com.bluelink.voice.common.BlueLinkAppProvider
import com.bluelink.voice.common.BluetoothDeviceModel
import com.bluelink.voice.domain.CallManager
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

class FindViewModel(
    private val repository: FindRepository,
    private val callManager: CallManager
) : ViewModel() {

    val uiState: StateFlow<FindUiState> = repository.uiState
    val userEvents: SharedFlow<String> = repository.userEvents

    fun onScreenStarted() {
        repository.onFindUiStarted()
    }

    fun onScreenStopped() {
        repository.onFindUiStopped()
    }

    fun refreshPermissionsAndProviders() {
        repository.refreshPermissionsAndProviders()
    }

    fun selectFriend(device: BluetoothDeviceModel) {
        repository.selectFriend(device)
    }

    fun connectSelectedFriend() {
        repository.connectSelectedFriend()
    }

    fun disconnectPeer() {
        repository.disconnectPeer()
    }

    fun approvePeerAuthorization() {
        repository.approvePeerAuthorization()
    }

    fun setTrustedAutoShare(enabled: Boolean) {
        repository.setTrustedAutoShare(enabled)
    }

    fun pingTrustedPeerDevice() {
        repository.pingTrustedPeerDevice()
    }

    fun startLocationSharing() {
        repository.startLocationSharing()
    }

    fun acceptIncomingShareRequest() {
        repository.acceptIncomingShareRequest()
    }

    fun declineIncomingShareRequest() {
        repository.declineIncomingShareRequest()
    }

    fun stopLocationSharing() {
        repository.stopLocationSharing()
    }

    fun refreshLocation() {
        repository.refreshLocation()
    }

    fun toggleSoundAlerts() {
        repository.updateAlertSettings { it.copy(soundEnabled = !it.soundEnabled) }
    }

    fun setVibrationEnabled(enabled: Boolean) {
        repository.updateAlertSettings { it.copy(vibrationEnabled = enabled) }
    }

    fun setAlertIntervalSeconds(seconds: Int) {
        repository.updateAlertSettings { it.copy(alertIntervalSeconds = seconds.coerceIn(3, 60)) }
    }

    fun setApproachThresholdMeters(meters: Float) {
        repository.updateAlertSettings { it.copy(approachThresholdMeters = meters.coerceIn(10f, 500f)) }
    }

    fun setBatterySaverMode(enabled: Boolean) {
        repository.setBatterySaverMode(enabled)
    }

    fun saveEmergencyContact(name: String, phoneNumber: String) {
        repository.saveEmergencyContact(name, phoneNumber)
    }

    fun startVoiceCallWithSelected(mode: CallMode) {
        val target = uiState.value.selectedFriend ?: return
        callManager.initiateCall(target, mode)
    }
}

class FindViewModelFactory(
    private val app: BlueLinkAppProvider
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(FindViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return FindViewModel(app.findRepository, app.callManager) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
