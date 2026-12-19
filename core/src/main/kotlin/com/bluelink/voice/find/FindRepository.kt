package com.bluelink.voice.find

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.os.BatteryManager
import android.os.Build
import com.bluelink.voice.bluetooth.BluetoothController
import com.bluelink.voice.common.BluetoothConnectionState
import com.bluelink.voice.common.BluetoothDeviceModel
import com.bluelink.voice.common.CallState
import com.bluelink.voice.common.Constants
import com.bluelink.voice.compass.CompassManager
import com.bluelink.voice.compass.OrientationProvider
import com.bluelink.voice.domain.CallManager
import com.bluelink.voice.location.BearingCalculator
import com.bluelink.voice.location.DeviceInfoPayload
import com.bluelink.voice.location.DistanceCalculator
import com.bluelink.voice.location.LocationExchange
import com.bluelink.voice.location.LocationProvider
import com.bluelink.voice.location.LocationQuality
import com.bluelink.voice.location.LocationTracker
import com.bluelink.voice.location.SharingConsentState
import com.bluelink.voice.permissions.PermissionManager
import com.bluelink.voice.proximity.ProximityAlertSettings
import com.bluelink.voice.proximity.ProximityManager
import com.bluelink.voice.service.FindLocationService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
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

/**
 * Coordinates offline GPS tracking, encrypted RFCOMM location exchange, compass heading,
 * BLE/Classic proximity monitoring, audible alerts, and [FindLocationService].
 * Never persists location coordinates or location history.
 */
class FindRepository(
    private val context: Context,
    private val bluetoothController: BluetoothController,
    private val callManager: CallManager
) {
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private val prefs: SharedPreferences =
        context.getSharedPreferences("bluelink_find_prefs", Context.MODE_PRIVATE)

    val locationProvider = LocationProvider(context)
    val locationTracker = LocationTracker()
    val locationExchange = LocationExchange(
        bluetoothController = bluetoothController,
        deviceIdentity = callManager.deviceIdentity,
        authorizedStorage = callManager.authorizedStorage,
        locationTracker = locationTracker
    )
    val orientationProvider = OrientationProvider(context)
    val compassManager = CompassManager(orientationProvider)
    val proximityManager = ProximityManager(context, bluetoothController, locationExchange)

    private val _uiState = MutableStateFlow(
        FindUiState(
            emergencyContactName = prefs.getString(KEY_EMERGENCY_NAME, "") ?: "",
            emergencyContactNumber = prefs.getString(KEY_EMERGENCY_NUMBER, "") ?: "",
            alertSettings = loadAlertSettings()
        )
    )
    val uiState: StateFlow<FindUiState> = _uiState.asStateFlow()

    private val _userEvents = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val userEvents: SharedFlow<String> = _userEvents.asSharedFlow()

    private var clockJob: Job? = null
    @Volatile
    private var isForegroundServiceRunning = false
    @Volatile
    private var isFindUiActive = false

    init {
        callManager.attachLocationExchange(locationExchange)
        proximityManager.updateAlertSettings(_uiState.value.alertSettings)

        scope.launch {
            bluetoothController.isBluetoothEnabled.collect { enabled ->
                _uiState.update { it.copy(isBluetoothEnabled = enabled) }
            }
        }

        scope.launch {
            bluetoothController.pairedDevices.collect { devices ->
                _uiState.update { state ->
                    val currentSelected = state.selectedFriend
                    val updatedSelected = currentSelected?.let { sel ->
                        devices.firstOrNull { it.address == sel.address } ?: sel
                    } ?: devices.firstOrNull()
                    state.copy(pairedDevices = devices, selectedFriend = updatedSelected)
                }
            }
        }

        scope.launch {
            bluetoothController.connectionState.collect { conn ->
                _uiState.update { state ->
                    val selected = when (conn) {
                        is BluetoothConnectionState.Connected -> conn.device
                        else -> state.selectedFriend
                    }
                    state.copy(connectionState = conn, selectedFriend = selected)
                }
                if (conn is BluetoothConnectionState.Connected) {
                    proximityManager.rssiMonitor.setTargetPeerAddress(conn.device.address)
                }
            }
        }

        scope.launch {
            callManager.callState.collect { callState ->
                val inCall = callState is CallState.InCall
                proximityManager.setVoiceCallActive(inCall)
                _uiState.update { it.copy(isInActiveVoiceCall = inCall) }
            }
        }

        scope.launch {
            callManager.authorizedStorage.authorizedDevices.collect {
                locationExchange.refreshAuthorizationState()
                refreshAutoShareToggleState()
                sendDeviceInfoSnapshot()
                maybeTriggerMutualTrustedAutoShare()
            }
        }

        scope.launch {
            locationProvider.isGpsEnabled.collect { enabled ->
                _uiState.update { it.copy(isGpsEnabled = enabled) }
                if (!enabled && _uiState.value.isSharingActive) {
                    locationProvider.stopUpdates()
                }
                sendDeviceInfoSnapshot()
                if (enabled) {
                    maybeTriggerMutualTrustedAutoShare()
                }
            }
        }

        scope.launch {
            locationProvider.statusError.collect { err ->
                _uiState.update { it.copy(locationStatusMessage = err) }
            }
        }

        scope.launch {
            locationProvider.latestFix.collect { snapshot ->
                if (snapshot != null) {
                    locationTracker.onLocalLocationReceived(snapshot)
                    compassManager.updateLocalLocation(
                        snapshot.latitude,
                        snapshot.longitude,
                        snapshot.altitudeMeters
                    )
                    if (_uiState.value.isSharingActive) {
                        locationExchange.sendLocalLocation(snapshot)
                    }
                    recomputeNavigationMetrics(evaluateAlert = false)
                }
            }
        }

        scope.launch {
            locationTracker.remoteLocation.collect {
                recomputeNavigationMetrics(evaluateAlert = true)
            }
        }

        scope.launch {
            locationExchange.consentState.collect { consent ->
                val active = consent is SharingConsentState.Active
                _uiState.update { it.copy(sharingConsentState = consent, isSharingActive = active) }
                when (consent) {
                    is SharingConsentState.Active -> {
                        startActiveLocationTracking(consent.device.name)
                    }
                    is SharingConsentState.Idle,
                    is SharingConsentState.Declined -> {
                        stopActiveLocationTracking()
                    }
                    else -> {}
                }
                recomputeNavigationMetrics(evaluateAlert = false)
            }
        }

        scope.launch {
            locationExchange.isEncryptedSessionReady.collect { ready ->
                _uiState.update { it.copy(isEncryptedSessionReady = ready) }
                if (ready) {
                    sendDeviceInfoSnapshot()
                    maybeTriggerMutualTrustedAutoShare()
                }
            }
        }

        scope.launch {
            locationExchange.isPeerAuthorized.collect { authorized ->
                _uiState.update { it.copy(isPeerAuthorized = authorized) }
                if (authorized) {
                    sendDeviceInfoSnapshot()
                    maybeTriggerMutualTrustedAutoShare()
                }
            }
        }

        scope.launch {
            locationExchange.peerDeviceInfo.collect { info ->
                _uiState.update { it.copy(peerDeviceInfo = info) }
                maybeTriggerMutualTrustedAutoShare()
            }
        }

        scope.launch {
            locationExchange.isMutuallyTrusted.collect { mutual ->
                _uiState.update { it.copy(isMutuallyTrusted = mutual) }
                if (mutual) {
                    maybeTriggerMutualTrustedAutoShare()
                }
            }
        }

        scope.launch {
            locationExchange.incomingRingAlert.collect { alertMsg ->
                proximityManager.alertManager.playRingBeaconAlert()
                _userEvents.emit("Finder alert: $alertMsg")
            }
        }

        scope.launch {
            locationExchange.verificationFingerprint.collect { fp ->
                _uiState.update { it.copy(verificationFingerprint = fp) }
            }
        }

        scope.launch {
            locationExchange.remoteRequestedRefresh.collect {
                locationProvider.requestSingleRefresh()
                locationProvider.latestFix.value?.let { fix ->
                    locationExchange.sendLocalLocation(fix)
                }
            }
        }

        scope.launch {
            locationExchange.events.collect { msg ->
                _userEvents.emit(msg)
            }
        }

        scope.launch {
            compassManager.compassState.collect { compass ->
                _uiState.update {
                    it.copy(
                        compassState = compass,
                        relativeAngleDegrees = compass.relativeArrowAngleDegrees
                    )
                }
            }
        }

        scope.launch {
            proximityManager.proximityState.collect { prox ->
                _uiState.update { it.copy(proximityState = prox) }
            }
        }
    }

    fun onFindUiStarted() {
        isFindUiActive = true
        refreshPermissionsAndProviders()
        compassManager.start()
        if (PermissionManager.hasLocationPermissions(context) && locationProvider.refreshProviderState()) {
            val interval = if (_uiState.value.batterySaverMode) {
                Constants.LOCATION_UPDATE_BATTERY_SAVER_MS
            } else {
                Constants.LOCATION_UPDATE_ACTIVE_MS
            }
            locationProvider.startUpdates(interval, Constants.LOCATION_MIN_DISTANCE_METERS)
        }
        startClockTick()
    }

    fun onFindUiStopped() {
        isFindUiActive = false
        compassManager.stop()
        if (!_uiState.value.isSharingActive) {
            locationProvider.stopUpdates()
            stopClockTick()
        }
    }

    fun refreshPermissionsAndProviders() {
        val hasLoc = PermissionManager.hasLocationPermissions(context)
        val hasFine = PermissionManager.hasFineLocationPermission(context)
        val hasBt = PermissionManager.hasBluetoothPermissions(context)
        val hasNotif = PermissionManager.hasNotificationPermission(context)
        val canFullScreen = PermissionManager.canUseFullScreenIntent(context)
        val gpsEnabled = locationProvider.refreshProviderState()
        val btEnabled = bluetoothController.isBluetoothEnabled.value

        _uiState.update {
            it.copy(
                hasLocationPermission = hasLoc,
                hasFineLocationPermission = hasFine,
                hasBluetoothPermissions = hasBt,
                hasNotificationPermission = hasNotif,
                canUseFullScreenIntent = canFullScreen,
                isGpsEnabled = gpsEnabled,
                isBluetoothEnabled = btEnabled
            )
        }
        refreshAutoShareToggleState()

        if (!hasLoc && _uiState.value.isSharingActive) {
            stopLocationSharing("Location permission revoked")
        } else {
            sendDeviceInfoSnapshot()
            maybeTriggerMutualTrustedAutoShare()
        }
    }

    fun selectFriend(device: BluetoothDeviceModel) {
        _uiState.update { it.copy(selectedFriend = device) }
        proximityManager.rssiMonitor.setTargetPeerAddress(device.address)
        refreshAutoShareToggleState()
    }

    fun connectSelectedFriend() {
        val target = _uiState.value.selectedFriend ?: run {
            scope.launch { _userEvents.emit("Select a paired friend device first") }
            return
        }
        bluetoothController.connectToDevice(target)
    }

    fun disconnectPeer() {
        stopLocationSharing("Disconnected by user")
        bluetoothController.disconnect("User disconnected from Find")
    }

    fun approvePeerAuthorization() {
        val conn = bluetoothController.connectionState.value as? BluetoothConnectionState.Connected ?: return
        val approved = locationExchange.approveCurrentPeer(conn.device)
        if (!approved) {
            scope.launch { _userEvents.emit("Waiting for encrypted key exchange to finish before verification") }
            return
        }
        refreshAutoShareToggleState()
        sendDeviceInfoSnapshot()
        maybeTriggerMutualTrustedAutoShare()
        scope.launch { _userEvents.emit("${conn.device.name} verified and trusted") }
    }

    fun setTrustedAutoShare(enabled: Boolean) {
        val targetAddress = (bluetoothController.connectionState.value as? BluetoothConnectionState.Connected)?.device?.address
            ?: _uiState.value.selectedFriend?.address
        if (targetAddress != null) {
            callManager.authorizedStorage.setFindAutoShareEnabled(targetAddress, enabled)
        }
        _uiState.update { it.copy(findAutoShareEnabled = enabled) }
        if (enabled) {
            locationExchange.resetManualStopFlag()
        }
        sendDeviceInfoSnapshot()
        if (enabled) {
            maybeTriggerMutualTrustedAutoShare()
        }
    }

    fun pingTrustedPeerDevice() {
        val conn = bluetoothController.connectionState.value as? BluetoothConnectionState.Connected ?: run {
            scope.launch { _userEvents.emit("Connect to a trusted friend first") }
            return
        }
        if (!_uiState.value.isPeerAuthorized) {
            scope.launch { _userEvents.emit("Verify & authorize ${conn.device.name} first") }
            return
        }
        if (locationExchange.sendRingAlert("Find device ring alert")) {
            _uiState.update { it.copy(lastRingAlertSentMs = System.currentTimeMillis()) }
            scope.launch { _userEvents.emit("Finder ring alert sent to ${conn.device.name}") }
        } else {
            scope.launch { _userEvents.emit("Unable to send finder alert — check encrypted connection") }
        }
    }

    @SuppressLint("MissingPermission")
    fun sendDeviceInfoSnapshot() {
        if (!locationExchange.isEncryptedSessionReady.value) return
        val conn = bluetoothController.connectionState.value as? BluetoothConnectionState.Connected
        val localModel = formatLocalDeviceModel()
        val (batteryPct, isCharging) = readBatteryStatus()
        val peerTrustsUs = conn != null && callManager.authorizedStorage.isDeviceAuthorized(conn.device.address)
        val autoShare = if (conn != null) {
            val authDev = callManager.authorizedStorage.getAuthorizedDevice(conn.device.address)
            authDev?.findAutoShareEnabled ?: true
        } else {
            _uiState.value.findAutoShareEnabled
        }

        val info = DeviceInfoPayload(
            deviceName = localModel,
            deviceIdentity = locationExchange.localIdentityLabel,
            batteryPercent = batteryPct,
            isCharging = isCharging,
            gpsEnabled = locationProvider.refreshProviderState(),
            hasLocationPermission = PermissionManager.hasLocationPermissions(context),
            hasCompass = orientationProvider.reading.value.hasCompassSensor,
            isDeviceAdminActive = false,
            peerTrustsUs = peerTrustsUs,
            autoShareEnabled = autoShare,
            timestampMs = System.currentTimeMillis()
        )
        locationExchange.sendDeviceInfo(info)
    }

    private fun refreshAutoShareToggleState() {
        val targetAddress = (bluetoothController.connectionState.value as? BluetoothConnectionState.Connected)?.device?.address
            ?: _uiState.value.selectedFriend?.address
        val autoEnabled = if (targetAddress != null) {
            callManager.authorizedStorage.getAuthorizedDevice(targetAddress)?.findAutoShareEnabled ?: true
        } else {
            true
        }
        _uiState.update { it.copy(findAutoShareEnabled = autoEnabled) }
    }

    private fun maybeTriggerMutualTrustedAutoShare() {
        val conn = bluetoothController.connectionState.value as? BluetoothConnectionState.Connected ?: return
        if (!locationExchange.isEncryptedSessionReady.value) return
        if (!callManager.authorizedStorage.isDeviceAuthorized(conn.device.address)) return
        if (!callManager.authorizedStorage.isFindAutoShareEnabled(conn.device.address)) return
        if (locationExchange.isUserManuallyStopped()) return
        val peerInfo = locationExchange.peerDeviceInfo.value ?: return
        if (!peerInfo.peerTrustsUs || !peerInfo.autoShareEnabled) return
        if (locationExchange.consentState.value !is SharingConsentState.Idle) return
        if (!PermissionManager.hasLocationPermissions(context) || !locationProvider.refreshProviderState()) return

        if (locationExchange.requestLocationSharing(isAuto = true)) {
            scope.launch {
                _userEvents.emit("Mutually verified & trusted — auto-sharing live GPS with ${conn.device.name}")
            }
        }
    }

    private fun readBatteryStatus(): Pair<Int, Boolean> {
        return try {
            val batteryIntent = context.registerReceiver(
                null,
                IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            ) ?: return -1 to false
            val level = batteryIntent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = batteryIntent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
            val pct = if (level >= 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else -1
            val status = batteryIntent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
            pct to charging
        } catch (_: Exception) {
            -1 to false
        }
    }

    fun startLocationSharing() {
        refreshPermissionsAndProviders()
        val state = _uiState.value
        if (!state.hasLocationPermission) {
            scope.launch { _userEvents.emit("Location permission is required to share coordinates") }
            return
        }
        if (!state.isGpsEnabled) {
            scope.launch { _userEvents.emit("Turn on GPS Location in device settings first") }
            return
        }
        if (state.connectionState !is BluetoothConnectionState.Connected) {
            scope.launch { _userEvents.emit("Connect to a friend over Bluetooth first") }
            return
        }
        locationExchange.requestLocationSharing()
    }

    fun acceptIncomingShareRequest() {
        refreshPermissionsAndProviders()
        val state = _uiState.value
        if (!state.hasLocationPermission) {
            scope.launch { _userEvents.emit("Grant Location permission before accepting sharing") }
            return
        }
        locationExchange.acceptIncomingShareRequest()
    }

    fun declineIncomingShareRequest() {
        locationExchange.declineOrStopSharing(notifyRemote = true, reason = "Request declined")
    }

    fun stopLocationSharing(reason: String = "Stopped by user") {
        locationExchange.declineOrStopSharing(notifyRemote = true, reason = reason)
        stopActiveLocationTracking()
    }

    fun refreshLocation() {
        refreshPermissionsAndProviders()
        locationProvider.requestSingleRefresh()
        if (_uiState.value.isSharingActive) {
            locationExchange.requestRemoteRefresh()
            locationProvider.latestFix.value?.let { fix ->
                locationExchange.sendLocalLocation(fix)
            }
        }
        recomputeNavigationMetrics(evaluateAlert = false)
    }

    fun setBatterySaverMode(enabled: Boolean) {
        _uiState.update { it.copy(batterySaverMode = enabled) }
        if (locationProvider.isTracking.value) {
            val interval = if (enabled) {
                Constants.LOCATION_UPDATE_BATTERY_SAVER_MS
            } else {
                Constants.LOCATION_UPDATE_ACTIVE_MS
            }
            locationProvider.startUpdates(interval, Constants.LOCATION_MIN_DISTANCE_METERS)
        }
    }

    fun updateAlertSettings(transform: (ProximityAlertSettings) -> ProximityAlertSettings) {
        val updated = transform(_uiState.value.alertSettings)
        proximityManager.updateAlertSettings(updated)
        saveAlertSettings(updated)
        _uiState.update { it.copy(alertSettings = updated) }
    }

    fun saveEmergencyContact(name: String, phoneNumber: String) {
        val cleanName = name.trim()
        val cleanPhone = phoneNumber.trim()
        prefs.edit()
            .putString(KEY_EMERGENCY_NAME, cleanName)
            .putString(KEY_EMERGENCY_NUMBER, cleanPhone)
            .apply()
        _uiState.update {
            it.copy(
                emergencyContactName = cleanName,
                emergencyContactNumber = cleanPhone
            )
        }
    }

    fun onForegroundServiceStateChanged(running: Boolean) {
        isForegroundServiceRunning = running
        _uiState.update { it.copy(isForegroundServiceRunning = running) }
    }

    fun cleanup() {
        stopLocationSharing("App shutting down")
        stopClockTick()
        compassManager.stop()
        locationProvider.cleanup()
        proximityManager.cleanup()
    }

    private fun startActiveLocationTracking(peerName: String) {
        val interval = if (_uiState.value.batterySaverMode) {
            Constants.LOCATION_UPDATE_BATTERY_SAVER_MS
        } else {
            Constants.LOCATION_UPDATE_ACTIVE_MS
        }
        locationProvider.startUpdates(interval, Constants.LOCATION_MIN_DISTANCE_METERS)
        locationProvider.requestSingleRefresh()
        proximityManager.startBleProximity()
        FindLocationService.startIfAllowed(context, peerName)
        startClockTick()
        locationProvider.latestFix.value?.let { fix ->
            locationExchange.sendLocalLocation(fix)
        }
    }

    private fun stopActiveLocationTracking() {
        if (!isFindUiActive) {
            locationProvider.stopUpdates()
            stopClockTick()
        }
        locationProvider.clearCachedFix()
        locationTracker.clearTemporaryData()
        proximityManager.stopBleProximity()
        proximityManager.alertManager.reset()
        FindLocationService.stop(context)
        recomputeNavigationMetrics(evaluateAlert = false)
    }

    private fun recomputeNavigationMetrics(evaluateAlert: Boolean) {
        val now = System.currentTimeMillis()
        val local = locationTracker.localLocation.value
        val remote = locationTracker.remoteLocation.value

        val localStale = local?.isStale(now) ?: false
        val remoteStale = remote?.isStale(now) ?: false

        if (local != null && remote != null) {
            val distMeters = DistanceCalculator.calculateDistanceMeters(
                local.snapshot.latitude,
                local.snapshot.longitude,
                remote.snapshot.latitude,
                remote.snapshot.longitude
            )
            val bearing = BearingCalculator.calculateInitialBearing(
                local.snapshot.latitude,
                local.snapshot.longitude,
                remote.snapshot.latitude,
                remote.snapshot.longitude
            )
            val destDirection = BearingCalculator.calculateDestinationDirection(
                local.snapshot.latitude,
                local.snapshot.longitude,
                remote.snapshot.latitude,
                remote.snapshot.longitude
            )
            val uncertainty = DistanceCalculator.combinedUncertaintyMeters(
                local.snapshot.accuracyMeters,
                remote.snapshot.accuracyMeters
            )

            compassManager.updateTargetBearing(bearing)

            if (evaluateAlert && _uiState.value.isSharingActive) {
                proximityManager.evaluateDistanceAlert(
                    distanceMeters = distMeters,
                    localAccuracyMeters = local.snapshot.accuracyMeters,
                    remoteAccuracyMeters = remote.snapshot.accuracyMeters,
                    isLocalStale = localStale,
                    isRemoteStale = remoteStale
                )
            }

            _uiState.update {
                it.copy(
                    localLocation = local,
                    remoteLocation = remote,
                    isLocalLocationStale = localStale,
                    isRemoteLocationStale = remoteStale,
                    localQuality = local.quality,
                    remoteQuality = remote.quality,
                    distanceMeters = distMeters,
                    distanceFormatted = DistanceCalculator.formatDistance(distMeters),
                    combinedAccuracyMeters = uncertainty,
                    targetBearingDegrees = bearing,
                    destinationDirectionDegrees = destDirection,
                    bearingCardinal = BearingCalculator.bearingToCardinal(bearing),
                    nowMs = now
                )
            }
        } else {
            compassManager.updateTargetBearing(null)
            _uiState.update {
                it.copy(
                    localLocation = local,
                    remoteLocation = remote,
                    isLocalLocationStale = localStale,
                    isRemoteLocationStale = remoteStale,
                    localQuality = local?.quality ?: LocationQuality.UNKNOWN,
                    remoteQuality = remote?.quality ?: LocationQuality.UNKNOWN,
                    distanceMeters = null,
                    distanceFormatted = "--",
                    combinedAccuracyMeters = null,
                    targetBearingDegrees = null,
                    destinationDirectionDegrees = null,
                    bearingCardinal = "--",
                    nowMs = now
                )
            }
        }
    }

    private fun startClockTick() {
        if (clockJob?.isActive == true) return
        clockJob = scope.launch {
            var ticks = 0
            while (isActive) {
                delay(1000L)
                ticks++
                val now = System.currentTimeMillis()
                val local = locationTracker.localLocation.value
                val remote = locationTracker.remoteLocation.value
                _uiState.update {
                    it.copy(
                        localLocation = local,
                        remoteLocation = remote,
                        isLocalLocationStale = local?.isStale(now) ?: false,
                        isRemoteLocationStale = remote?.isStale(now) ?: false,
                        nowMs = now
                    )
                }
                if (ticks % 30 == 0 && locationExchange.isEncryptedSessionReady.value) {
                    sendDeviceInfoSnapshot()
                }
            }
        }
    }

    private fun stopClockTick() {
        clockJob?.cancel()
        clockJob = null
    }

    private fun loadAlertSettings(): ProximityAlertSettings {
        return ProximityAlertSettings(
            soundEnabled = prefs.getBoolean(KEY_SOUND_ENABLED, true),
            vibrationEnabled = prefs.getBoolean(KEY_VIBRATION_ENABLED, true),
            alertIntervalSeconds = prefs.getInt(KEY_ALERT_INTERVAL_SEC, 10),
            approachThresholdMeters = prefs.getFloat(KEY_APPROACH_THRESHOLD_M, 50f)
        )
    }

    private fun saveAlertSettings(settings: ProximityAlertSettings) {
        prefs.edit()
            .putBoolean(KEY_SOUND_ENABLED, settings.soundEnabled)
            .putBoolean(KEY_VIBRATION_ENABLED, settings.vibrationEnabled)
            .putInt(KEY_ALERT_INTERVAL_SEC, settings.alertIntervalSeconds)
            .putFloat(KEY_APPROACH_THRESHOLD_M, settings.approachThresholdMeters)
            .apply()
    }

    private fun formatLocalDeviceModel(): String {
        val manufacturer = Build.MANUFACTURER?.trim().orEmpty()
        val model = Build.MODEL?.trim().orEmpty()
        return when {
            model.isBlank() -> manufacturer.ifBlank { "Android Device" }
            manufacturer.isBlank() -> model
            model.startsWith(manufacturer, ignoreCase = true) -> model
            else -> "${manufacturer.replaceFirstChar { it.uppercaseChar() }} $model"
        }
    }

    companion object {
        private const val KEY_EMERGENCY_NAME = "emergency_name"
        private const val KEY_EMERGENCY_NUMBER = "emergency_number"
        private const val KEY_SOUND_ENABLED = "alert_sound_enabled"
        private const val KEY_VIBRATION_ENABLED = "alert_vibration_enabled"
        private const val KEY_ALERT_INTERVAL_SEC = "alert_interval_sec"
        private const val KEY_APPROACH_THRESHOLD_M = "alert_threshold_m"
    }
}
