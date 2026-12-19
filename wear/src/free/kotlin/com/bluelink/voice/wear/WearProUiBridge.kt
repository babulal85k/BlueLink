package com.bluelink.voice.wear

import androidx.wear.compose.foundation.lazy.TransformingLazyColumnScope
import androidx.wear.compose.material3.lazy.TransformationSpec
import com.bluelink.voice.common.BluetoothConnectionState
import com.bluelink.voice.pro.wear.WearProSyncPayload
import com.bluelink.voice.security.AuthorizedDevice

fun TransformingLazyColumnScope.wearProQuickSection(
    transformationSpec: TransformationSpec,
    connectionState: BluetoothConnectionState,
    isVerified: Boolean,
    verifiedDevices: List<AuthorizedDevice>,
    syncedPayload: WearProSyncPayload?,
    onQuickCallConnected: () -> Unit,
    onQuickPingConnected: () -> Unit,
    onConnectShortcut: (address: String, name: String) -> Unit
) {
    // Intentionally empty in Free Wear OS flavor.
}
