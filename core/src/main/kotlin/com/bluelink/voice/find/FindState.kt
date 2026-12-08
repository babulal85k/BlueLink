package com.bluelink.voice.find

import com.bluelink.voice.common.BluetoothConnectionState
import com.bluelink.voice.common.BluetoothDeviceModel
import com.bluelink.voice.compass.CompassAccuracy
import com.bluelink.voice.compass.CompassState
import com.bluelink.voice.location.DeviceInfoPayload
import com.bluelink.voice.location.LocationQuality
import com.bluelink.voice.location.SharingConsentState
import com.bluelink.voice.location.TrackedLocation
import com.bluelink.voice.proximity.ConnectionStability
import com.bluelink.voice.proximity.ProximityAlertSettings
import com.bluelink.voice.proximity.ProximityState
import com.bluelink.voice.proximity.SignalQuality
import com.bluelink.voice.proximity.SignalTrend
import com.bluelink.voice.security.VerificationFingerprint

data class FindUiState(
    // Hardware & Permissions
    val isBluetoothEnabled: Boolean = false,
    val isGpsEnabled: Boolean = false,
    val hasLocationPermission: Boolean = false,
    val hasFineLocationPermission: Boolean = false,
    val hasBluetoothPermissions: Boolean = false,
    val hasNotificationPermission: Boolean = false,
    val canUseFullScreenIntent: Boolean = true,
    val findAutoShareEnabled: Boolean = true,

    // Peer & Connection
    val pairedDevices: List<BluetoothDeviceModel> = emptyList(),
    val selectedFriend: BluetoothDeviceModel? = null,
    val connectionState: BluetoothConnectionState = BluetoothConnectionState.Disconnected,
    val isEncryptedSessionReady: Boolean = false,
    val isPeerAuthorized: Boolean = false,
    val isMutuallyTrusted: Boolean = false,
    val peerDeviceInfo: DeviceInfoPayload? = null,
    val lastRingAlertSentMs: Long? = null,
    val verificationFingerprint: VerificationFingerprint? = null,

    // Sharing Consent & Service
    val sharingConsentState: SharingConsentState = SharingConsentState.Idle,
    val isSharingActive: Boolean = false,
    val isForegroundServiceRunning: Boolean = false,
    val batterySaverMode: Boolean = false,
    val isInActiveVoiceCall: Boolean = false,

    // Local & Remote GPS
    val localLocation: TrackedLocation? = null,
    val remoteLocation: TrackedLocation? = null,
    val isLocalLocationStale: Boolean = false,
    val isRemoteLocationStale: Boolean = false,
    val localQuality: LocationQuality = LocationQuality.UNKNOWN,
    val remoteQuality: LocationQuality = LocationQuality.UNKNOWN,
    val locationStatusMessage: String? = null,

    // Distance & Bearing
    val distanceMeters: Double? = null,
    val distanceFormatted: String = "--",
    val combinedAccuracyMeters: Float? = null,
    val targetBearingDegrees: Double? = null,
    val destinationDirectionDegrees: Double? = null,
    val bearingCardinal: String = "--",
    val relativeAngleDegrees: Float = 0f,

    // Compass
    val compassState: CompassState = CompassState(),

    // Proximity & Signal
    val proximityState: ProximityState = ProximityState(),
    val alertSettings: ProximityAlertSettings = ProximityAlertSettings(),

    // Emergency Contact
    val emergencyContactName: String = "",
    val emergencyContactNumber: String = "",

    // Live UI clock tick (for "Xs ago" age labels)
    val nowMs: Long = System.currentTimeMillis()
) {
    val signalQuality: SignalQuality get() = proximityState.signalQuality
    val signalTrend: SignalTrend get() = proximityState.signalTrend
    val connectionStability: ConnectionStability get() = proximityState.connectionStability
    val compassAccuracy: CompassAccuracy get() = compassState.accuracy
}
