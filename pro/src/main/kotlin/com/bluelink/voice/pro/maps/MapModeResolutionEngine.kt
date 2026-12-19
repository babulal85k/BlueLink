package com.bluelink.voice.pro.maps

import com.bluelink.voice.map.MapDisplayMode

/**
 * Deterministic state machine deciding what the BlueLink Pro Find map displays for every
 * combination of mode (Radar / Street / Hybrid), network connectivity, installed offline MBTiles,
 * provider configuration, and tile/style load errors.
 *
 * Guarantees:
 * - Street is the default map mode when internet connectivity is available.
 * - Online tiles are NEVER silently requested when offline.
 * - Offline Street/Hybrid falls back to imported MBTiles, or offers Radar mode with an explicit explanation (never blank).
 * - Hybrid NEVER simulates satellite imagery with standard street tiles.
 */
sealed class ResolvedFindMapState {
    data object Radar : ResolvedFindMapState()

    data class OnlineStreet(
        val provider: OnlineMapProviderConfig
    ) : ResolvedFindMapState()

    data class OnlineHybrid(
        val provider: OnlineMapProviderConfig
    ) : ResolvedFindMapState()

    data class HybridProviderUnconfigured(
        val reason: String
    ) : ResolvedFindMapState()

    data class OnlineProviderError(
        val provider: OnlineMapProviderConfig,
        val errorMessage: String,
        val hasOfflineMbtilesFallback: Boolean
    ) : ResolvedFindMapState()

    data class OfflineMbtilesFallback(
        val bannerMessage: String
    ) : ResolvedFindMapState()

    data class OfflineNoMapsOfferRadar(
        val title: String,
        val explanation: String
    ) : ResolvedFindMapState()
}

object MapModeResolutionEngine {

    /**
     * In BlueLink Pro, default to STREET when internet connectivity is available.
     * When offline, use STREET if an offline MBTiles package is installed, otherwise RADAR.
     */
    fun defaultMapMode(
        isOnline: Boolean,
        hasValidOfflineMbtiles: Boolean
    ): MapDisplayMode {
        return when {
            isOnline -> MapDisplayMode.STREET
            hasValidOfflineMbtiles -> MapDisplayMode.STREET
            else -> MapDisplayMode.RADAR
        }
    }

    fun resolve(
        requestedMode: MapDisplayMode,
        isOnline: Boolean,
        hasValidOfflineMbtiles: Boolean,
        streetProvider: OnlineMapProviderConfig,
        hybridProvider: OnlineMapProviderConfig?,
        providerErrorMessage: String? = null
    ): ResolvedFindMapState {
        return when (requestedMode) {
            MapDisplayMode.RADAR -> ResolvedFindMapState.Radar

            MapDisplayMode.STREET -> {
                if (!isOnline) {
                    if (hasValidOfflineMbtiles) {
                        ResolvedFindMapState.OfflineMbtilesFallback(
                            bannerMessage = "Offline mode — online street tiles paused. Showing your imported offline MBTiles map."
                        )
                    } else {
                        ResolvedFindMapState.OfflineNoMapsOfferRadar(
                            title = "You Are Offline",
                            explanation = "Online street maps require an internet connection, and no offline MBTiles map package is installed yet. Switch to Radar mode or import an offline MBTiles package."
                        )
                    }
                } else if (!providerErrorMessage.isNullOrBlank()) {
                    ResolvedFindMapState.OnlineProviderError(
                        provider = streetProvider,
                        errorMessage = providerErrorMessage,
                        hasOfflineMbtilesFallback = hasValidOfflineMbtiles
                    )
                } else {
                    ResolvedFindMapState.OnlineStreet(provider = streetProvider)
                }
            }

            MapDisplayMode.HYBRID -> {
                if (!isOnline) {
                    if (hasValidOfflineMbtiles) {
                        ResolvedFindMapState.OfflineMbtilesFallback(
                            bannerMessage = "Offline mode — online satellite Hybrid tiles paused. Showing your imported offline MBTiles map."
                        )
                    } else {
                        ResolvedFindMapState.OfflineNoMapsOfferRadar(
                            title = "Offline • Hybrid Unavailable",
                            explanation = "Online satellite Hybrid imagery is unavailable offline and no offline MBTiles package is installed. Switch to Radar mode or import an offline map."
                        )
                    }
                } else if (hybridProvider == null || !hybridProvider.supportsSatelliteHybrid || !hybridProvider.isValidForFormat()) {
                    ResolvedFindMapState.HybridProviderUnconfigured(
                        reason = "Hybrid mode requires a configured satellite imagery + street labels provider. BlueLink Pro does not simulate satellite imagery using ordinary street tiles."
                    )
                } else if (!providerErrorMessage.isNullOrBlank()) {
                    ResolvedFindMapState.OnlineProviderError(
                        provider = hybridProvider,
                        errorMessage = providerErrorMessage,
                        hasOfflineMbtilesFallback = hasValidOfflineMbtiles
                    )
                } else {
                    ResolvedFindMapState.OnlineHybrid(provider = hybridProvider)
                }
            }
        }
    }
}
