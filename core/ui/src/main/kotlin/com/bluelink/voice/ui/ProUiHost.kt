package com.bluelink.voice.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bluelink.voice.find.FindUiState
import com.bluelink.voice.map.MapDisplayMode
import com.bluelink.voice.map.OfflineMapCoverageStatus
import com.bluelink.voice.map.OfflineMapPackage
import com.bluelink.voice.ui.viewmodel.VoiceCallViewModel

/**
 * Extension point injected by the standalone `:pro` application module.
 * BlueLink Free (`:app`) uses [FreeOnlyUiHost], keeping Free 100% offline with zero Pro UI,
 * zero login screens, zero online map endpoints, and zero Global Track code compiled into Free.
 */
interface ProUiHost {
    val isProEdition: Boolean
        get() = false

    val supportsOnlineMaps: Boolean
        get() = false

    val displayName: String
        get() = "BlueLink"

    val subtitle: String
        get() = "Offline P2P • E2EE"

    val privacyPolicyUrl: String
        get() = "https://github.com/babulal85k/BlueLink/blob/main/PRIVACY_POLICY.md"

    val privacyPolicyBadgeText: String
        get() = "Privacy Policy • 100% Offline"

    /**
     * In BlueLink Pro, checks if live internet connectivity is available so Find defaults
     * to Street mode. In BlueLink Free, always returns false without touching network APIs.
     */
    fun isOnlineForDefaultStreetMap(context: Context): Boolean = false

    @Composable
    fun AccountTopBarButton(
        onOpenAccount: () -> Unit
    ) {
        // No-op in Free edition
    }

    @Composable
    fun AccountFlowOverlay(
        onCloseToOffline: () -> Unit,
        onOpenGlobalTrack: () -> Unit
    ) {
        // No-op in Free edition
    }

    @Composable
    fun DashboardEntryCard(
        onOpenProHub: (initialSection: Int) -> Unit,
        modifier: Modifier
    ) {
        // No-op in Free edition
    }

    @Composable
    fun ProHubOverlay(
        viewModel: VoiceCallViewModel,
        initialSection: Int,
        onClose: () -> Unit
    ) {
        // No-op in Free edition
    }

    @Composable
    fun ProOnlineMapSection(
        state: FindUiState,
        friendName: String,
        displayMode: MapDisplayMode,
        activeOfflinePackage: OfflineMapPackage?,
        coverageStatus: OfflineMapCoverageStatus,
        onSelectMapMode: (MapDisplayMode) -> Unit,
        onOpenMapManager: () -> Unit,
        onSwitchToRadar: () -> Unit,
        onStopSharing: () -> Unit,
        onRequestLocationPermission: () -> Unit,
        mapHeight: Dp = 320.dp
    ) {
        // No-op in Free edition
    }
}

object FreeOnlyUiHost : ProUiHost

val LocalProUiHost = staticCompositionLocalOf<ProUiHost> { FreeOnlyUiHost }
