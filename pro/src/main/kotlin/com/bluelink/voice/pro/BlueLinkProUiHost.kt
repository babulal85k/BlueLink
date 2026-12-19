package com.bluelink.voice.pro

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bluelink.voice.find.FindUiState
import com.bluelink.voice.map.MapDisplayMode
import com.bluelink.voice.map.OfflineMapCoverageStatus
import com.bluelink.voice.map.OfflineMapPackage
import com.bluelink.voice.pro.auth.ProAuthFlowScreen
import com.bluelink.voice.pro.maps.MapConnectivityMonitor
import com.bluelink.voice.pro.maps.ProOnlineStreetMapCard
import com.bluelink.voice.ui.ProUiHost
import com.bluelink.voice.ui.components.ModernIconBadge
import com.bluelink.voice.ui.components.ModernSurfaceCard
import com.bluelink.voice.ui.theme.BlueLinkAmber
import com.bluelink.voice.ui.viewmodel.VoiceCallViewModel

object BlueLinkProUiHost : ProUiHost {
    override val isProEdition: Boolean = true
    override val supportsOnlineMaps: Boolean = true
    override val displayName: String = "BlueLink Pro"
    override val subtitle: String = "Global Track • Online Maps • E2EE"
    override val privacyPolicyUrl: String =
        "https://github.com/babulal85k/BlueLink/blob/main/PRIVACY_POLICY_PRO.md"
    override val privacyPolicyBadgeText: String = "Privacy Policy • BlueLink Pro"

    override fun isOnlineForDefaultStreetMap(context: Context): Boolean {
        return MapConnectivityMonitor.isCurrentlyOnline(context)
    }

    @Composable
    override fun AccountTopBarButton(
        onOpenAccount: () -> Unit
    ) {
        FilledTonalIconButton(
            onClick = onOpenAccount,
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = BlueLinkAmber.copy(alpha = 0.16f),
                contentColor = BlueLinkAmber
            ),
            modifier = Modifier.size(38.dp)
        ) {
            Icon(
                imageVector = Icons.Default.AccountCircle,
                contentDescription = "BlueLink Pro Account",
                modifier = Modifier.size(20.dp)
            )
        }
    }

    @Composable
    override fun AccountFlowOverlay(
        onCloseToOffline: () -> Unit,
        onOpenGlobalTrack: () -> Unit
    ) {
        ProAuthFlowScreen(
            onContinueOffline = onCloseToOffline,
            onOpenGlobalTrack = onOpenGlobalTrack
        )
    }

    @Composable
    override fun DashboardEntryCard(
        onOpenProHub: (initialSection: Int) -> Unit,
        modifier: Modifier
    ) {
        ModernSurfaceCard(
            onClick = { onOpenProHub(0) },
            borderColor = BlueLinkAmber.copy(alpha = 0.45f),
            modifier = modifier
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ModernIconBadge(
                    icon = Icons.Default.WorkspacePremium,
                    tint = BlueLinkAmber,
                    size = 42.dp,
                    iconSize = 22.dp
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "BlueLink Pro Suite",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Surface(
                            shape = CircleShape,
                            color = BlueLinkAmber.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, BlueLinkAmber.copy(alpha = 0.45f))
                        ) {
                            Text(
                                text = "PRO",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = BlueLinkAmber,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Global Track • Online Maps • Groups • Vault • Admin",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "Open BlueLink Pro Suite",
                    tint = BlueLinkAmber,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }

    @Composable
    override fun ProHubOverlay(
        viewModel: VoiceCallViewModel,
        initialSection: Int,
        onClose: () -> Unit
    ) {
        ProHubScreen(
            viewModel = viewModel,
            onClose = onClose,
            initialSection = initialSection
        )
    }

    @Composable
    override fun ProOnlineMapSection(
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
        mapHeight: Dp
    ) {
        ProOnlineStreetMapCard(
            state = state,
            friendName = friendName,
            displayMode = displayMode,
            activeOfflinePackage = activeOfflinePackage,
            coverageStatus = coverageStatus,
            onSelectMapMode = onSelectMapMode,
            onOpenMapManager = onOpenMapManager,
            onSwitchToRadar = onSwitchToRadar,
            onStopSharing = onStopSharing,
            onRequestLocationPermission = onRequestLocationPermission,
            mapHeight = mapHeight
        )
    }
}
