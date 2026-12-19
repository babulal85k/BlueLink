package com.bluelink.voice.pro.maps

import com.bluelink.voice.map.MapDisplayMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProOnlineMapProviderTest {

    @Test
    fun openStreetMapTestingProvider_enforcesTileUsagePolicyAndAttribution() {
        val osm = OnlineMapProviderRegistry.OPEN_STREET_MAP_TESTING
        assertTrue(osm.isValidForFormat())
        assertEquals("https://tile.openstreetmap.org/{z}/{x}/{y}.png", osm.resolvedTileUrl())
        assertEquals("© OpenStreetMap contributors", osm.attributionText)
        assertTrue(osm.isCommunityTestingServer)
        assertFalse(osm.allowsOfflinePrefetch)
        assertFalse(CompliantMapHttpClient.isOfflinePrefetchAllowed(osm))
        assertFalse(osm.supportsSatelliteHybrid)

        val userAgent = CompliantMapHttpClient.buildUserAgent("1.0.0-pro", "com.bluelink.voice.pro")
        assertTrue(userAgent.contains("BlueLinkPro/1.0.0-pro"))
        assertTrue(userAgent.contains("com.bluelink.voice.pro"))
    }

    @Test
    fun hostedProviders_supportRasterVectorAndQueryOrHeaderAuth() {
        val vectorProvider = OnlineMapProviderRegistry.createHostedStreetProvider(
            displayName = "Hosted Vector Map",
            format = MapProviderTileFormat.VECTOR_STYLE_JSON,
            endpointUrl = "https://maps.example.com/styles/streets/style.json",
            attributionText = "© Example Maps • © OpenStreetMap contributors",
            auth = MapProviderAuth.QueryParam("key", "secret123")
        ).getOrThrow()

        assertTrue(vectorProvider.isValidForFormat())
        assertEquals(
            "https://maps.example.com/styles/streets/style.json?key=secret123",
            vectorProvider.resolvedStyleJsonUrl()
        )
        assertEquals("maps.example.com", vectorProvider.primaryHost())

        // Non-HTTPS URLs must be rejected
        val insecure = OnlineMapProviderRegistry.createHostedStreetProvider(
            displayName = "Insecure",
            format = MapProviderTileFormat.RASTER_XYZ,
            endpointUrl = "http://tiles.example.com/{z}/{x}/{y}.png",
            attributionText = "© Example"
        )
        assertTrue(insecure.isFailure)
    }

    @Test
    fun hybridProvider_neverSimulatesSatelliteUsingOrdinaryStreetTiles() {
        val fakeHybrid = OnlineMapProviderRegistry.createGenuineHybridProvider(
            displayName = "Fake OSM Hybrid",
            satelliteTileUrl = "https://tile.openstreetmap.org/{z}/{x}/{y}.png",
            streetLabelsOverlayUrl = null,
            attributionText = "© OpenStreetMap contributors"
        )
        assertTrue(fakeHybrid.isFailure)

        val realHybrid = OnlineMapProviderRegistry.createGenuineHybridProvider(
            displayName = "Hosted Satellite Hybrid",
            satelliteTileUrl = "https://sat.example.com/imagery/{z}/{x}/{y}.jpg",
            streetLabelsOverlayUrl = "https://sat.example.com/labels/{z}/{x}/{y}.png",
            attributionText = "© Satellite Imagery Provider",
            auth = MapProviderAuth.QueryParam("apikey", "sat_key")
        ).getOrThrow()

        assertTrue(realHybrid.supportsSatelliteHybrid)
        assertTrue(realHybrid.isValidForFormat())
        assertEquals(
            "https://sat.example.com/imagery/{z}/{x}/{y}.jpg?apikey=sat_key",
            realHybrid.resolvedTileUrl()
        )
        assertEquals(
            "https://sat.example.com/labels/{z}/{x}/{y}.png?apikey=sat_key",
            realHybrid.resolvedLabelOverlayUrl()
        )
    }

    @Test
    fun defaultMapMode_isStreetWhenOnline_andFallsBackWhenOffline() {
        // Online -> always default to STREET
        assertEquals(MapDisplayMode.STREET, MapModeResolutionEngine.defaultMapMode(isOnline = true, hasValidOfflineMbtiles = false))
        assertEquals(MapDisplayMode.STREET, MapModeResolutionEngine.defaultMapMode(isOnline = true, hasValidOfflineMbtiles = true))

        // Offline with imported MBTiles -> STREET (offline MBTiles)
        assertEquals(MapDisplayMode.STREET, MapModeResolutionEngine.defaultMapMode(isOnline = false, hasValidOfflineMbtiles = true))

        // Offline with no MBTiles -> RADAR
        assertEquals(MapDisplayMode.RADAR, MapModeResolutionEngine.defaultMapMode(isOnline = false, hasValidOfflineMbtiles = false))
    }

    @Test
    fun resolutionEngine_handlesOnlineStreetProviderFailureOfflineMbtilesRadarAndNetworkSwitching() {
        val osm = OnlineMapProviderRegistry.OPEN_STREET_MAP_TESTING
        val realHybrid = OnlineMapProviderRegistry.createGenuineHybridProvider(
            displayName = "Satellite Pro",
            satelliteTileUrl = "https://sat.example.com/{z}/{x}/{y}.jpg",
            streetLabelsOverlayUrl = "https://sat.example.com/labels/{z}/{x}/{y}.png",
            attributionText = "© Satellite Pro"
        ).getOrThrow()

        // 1. Online + Street -> OnlineStreet with OSM testing provider
        val onlineStreet = MapModeResolutionEngine.resolve(
            requestedMode = MapDisplayMode.STREET,
            isOnline = true,
            hasValidOfflineMbtiles = false,
            streetProvider = osm,
            hybridProvider = null
        )
        assertTrue(onlineStreet is ResolvedFindMapState.OnlineStreet)
        assertEquals(osm.attributionText, (onlineStreet as ResolvedFindMapState.OnlineStreet).provider.attributionText)

        // 2. Online + provider error -> OnlineProviderError (with retry & offline fallback indicator)
        val providerFailed = MapModeResolutionEngine.resolve(
            requestedMode = MapDisplayMode.STREET,
            isOnline = true,
            hasValidOfflineMbtiles = true,
            streetProvider = osm,
            hybridProvider = null,
            providerErrorMessage = "HTTP 503 Tile server temporarily unavailable"
        )
        assertTrue(providerFailed is ResolvedFindMapState.OnlineProviderError)
        assertTrue((providerFailed as ResolvedFindMapState.OnlineProviderError).hasOfflineMbtilesFallback)

        // 3. Network drops offline WITH imported MBTiles -> OfflineMbtilesFallback (never online tiles!)
        val offlineWithMbtiles = MapModeResolutionEngine.resolve(
            requestedMode = MapDisplayMode.STREET,
            isOnline = false,
            hasValidOfflineMbtiles = true,
            streetProvider = osm,
            hybridProvider = realHybrid
        )
        assertTrue(offlineWithMbtiles is ResolvedFindMapState.OfflineMbtilesFallback)

        // 4. Network drops offline WITHOUT MBTiles -> OfflineNoMapsOfferRadar (never blank map!)
        val offlineNoMaps = MapModeResolutionEngine.resolve(
            requestedMode = MapDisplayMode.STREET,
            isOnline = false,
            hasValidOfflineMbtiles = false,
            streetProvider = osm,
            hybridProvider = realHybrid
        )
        assertTrue(offlineNoMaps is ResolvedFindMapState.OfflineNoMapsOfferRadar)
        assertNotNull((offlineNoMaps as ResolvedFindMapState.OfflineNoMapsOfferRadar).explanation)

        // 5. Network returns online -> recovers to OnlineStreet automatically
        val backOnline = MapModeResolutionEngine.resolve(
            requestedMode = MapDisplayMode.STREET,
            isOnline = true,
            hasValidOfflineMbtiles = false,
            streetProvider = osm,
            hybridProvider = null
        )
        assertTrue(backOnline is ResolvedFindMapState.OnlineStreet)

        // 6. Hybrid without genuine satellite provider -> HybridProviderUnconfigured
        val unconfiguredHybrid = MapModeResolutionEngine.resolve(
            requestedMode = MapDisplayMode.HYBRID,
            isOnline = true,
            hasValidOfflineMbtiles = true,
            streetProvider = osm,
            hybridProvider = null
        )
        assertTrue(unconfiguredHybrid is ResolvedFindMapState.HybridProviderUnconfigured)

        // 7. Hybrid with genuine satellite provider when online -> OnlineHybrid
        val configuredHybrid = MapModeResolutionEngine.resolve(
            requestedMode = MapDisplayMode.HYBRID,
            isOnline = true,
            hasValidOfflineMbtiles = false,
            streetProvider = osm,
            hybridProvider = realHybrid
        )
        assertTrue(configuredHybrid is ResolvedFindMapState.OnlineHybrid)

        // 8. Radar mode always stays Radar regardless of network
        assertEquals(
            ResolvedFindMapState.Radar,
            MapModeResolutionEngine.resolve(
                requestedMode = MapDisplayMode.RADAR,
                isOnline = false,
                hasValidOfflineMbtiles = false,
                streetProvider = osm,
                hybridProvider = null
            )
        )
    }
}
