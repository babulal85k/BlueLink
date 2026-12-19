package com.bluelink.voice.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineMapMetadataParserTest {

    @Test
    fun `parseBoundsCsv validates bounds and containment`() {
        val bounds = OfflineMapMetadataParser.parseBoundsCsv("-122.5, 37.7, -122.3, 37.85")
        assertNotNull(bounds)
        assertTrue(bounds!!.isValid())
        assertTrue(bounds.contains(37.7749, -122.4194))
        assertFalse(bounds.contains(34.0522, -118.2437))

        assertNull(OfflineMapMetadataParser.parseBoundsCsv("-122.0, 38.0, -123.0, 39.0"))
        assertNull(OfflineMapMetadataParser.parseBoundsCsv("invalid,bounds"))
    }

    @Test
    fun `parseVectorLayersFromTileJson extracts unique layer ids`() {
        val tileJson = """
            {
              "vector_layers": [
                { "id": "water", "minzoom": 0, "maxzoom": 14 },
                { "id": "transportation", "minzoom": 4, "maxzoom": 14 },
                { "id": "building", "minzoom": 13, "maxzoom": 14 },
                { "id": "water", "minzoom": 0, "maxzoom": 14 }
              ]
            }
        """.trimIndent()

        val layers = OfflineMapMetadataParser.parseVectorLayersFromTileJson(tileJson)
        assertEquals(listOf("water", "transportation", "building"), layers)
        assertEquals(emptyList<String>(), OfflineMapMetadataParser.parseVectorLayersFromTileJson("{}"))
    }

    @Test
    fun `parsePmTilesHeader parses valid v3 header and rejects corrupt header`() {
        val header = ByteArray(127)
        "PMTiles".encodeToByteArray().copyInto(header, 0)
        header[7] = 3 // v3
        writeInt64LE(header, 64, 4200L) // addressedTileCount
        header[97] = 1 // MVT vector
        header[98] = 2 // minZoom
        header[99] = 15 // maxZoom
        writeInt32LE(header, 100, (-122.5 * 1e7).toInt())
        writeInt32LE(header, 104, (37.6 * 1e7).toInt())
        writeInt32LE(header, 108, (-122.3 * 1e7).toInt())
        writeInt32LE(header, 112, (37.9 * 1e7).toInt())

        val info = OfflineMapMetadataParser.parsePmTilesHeader(header)
        assertNotNull(info)
        assertEquals(3, info!!.specVersion)
        assertEquals(OfflineMapFormat.PMTILES_VECTOR, info.format)
        assertEquals(2, info.minZoom)
        assertEquals(15, info.maxZoom)
        assertEquals(4200L, info.addressedTileCount)
        assertNotNull(info.bounds)
        assertTrue(info.bounds!!.contains(37.75, -122.4))

        assertNull(OfflineMapMetadataParser.parsePmTilesHeader("NOT_PMTILES".encodeToByteArray()))
        assertNull(OfflineMapMetadataParser.parsePmTilesHeader(ByteArray(32)))
    }

    @Test
    fun `magic header checks identify sqlite and pmtiles`() {
        val sqlite = "SQLite format 3\u0000extra".encodeToByteArray()
        assertTrue(OfflineMapMetadataParser.isSqliteHeader(sqlite))
        assertFalse(OfflineMapMetadataParser.isPmTilesHeader(sqlite))

        val pmtiles = "PMTiles\u0003".encodeToByteArray()
        assertTrue(OfflineMapMetadataParser.isPmTilesHeader(pmtiles))
        assertFalse(OfflineMapMetadataParser.isSqliteHeader(pmtiles))
    }

    @Test
    fun `resolveDefaultMapMode defaults to hybrid with valid package and falls back to radar`() {
        val validPkg = samplePackage(id = "p1", bounds = null, isValid = true)
        val invalidPkg = samplePackage(id = "p2", bounds = null, isValid = false)

        assertEquals(
            MapDisplayMode.RADAR,
            OfflineMapMetadataParser.resolveDefaultMapMode(emptyList(), null)
        )
        assertEquals(
            MapDisplayMode.RADAR,
            OfflineMapMetadataParser.resolveDefaultMapMode(listOf(invalidPkg), invalidPkg)
        )
        assertEquals(
            MapDisplayMode.HYBRID,
            OfflineMapMetadataParser.resolveDefaultMapMode(listOf(validPkg), validPkg)
        )
    }

    @Test
    fun `evaluateCoverage detects covered, partial, area not covered, and empty states`() {
        assertEquals(
            OfflineMapCoverageStatus.NoMapsInstalled,
            OfflineMapMetadataParser.evaluateCoverage(null, emptyList(), 37.77 to -122.42, null)
        )

        val sfPkg = samplePackage(
            id = "sf",
            name = "San Francisco",
            bounds = MapBounds(-122.55, 37.65, -122.30, 37.85),
            isValid = true
        )
        val nyPkg = samplePackage(
            id = "ny",
            name = "New York",
            bounds = MapBounds(-74.10, 40.60, -73.80, 40.90),
            isValid = true
        )

        val covered = OfflineMapMetadataParser.evaluateCoverage(
            activePackage = sfPkg,
            installedPackages = listOf(sfPkg, nyPkg),
            localLatLon = 37.77 to -122.42,
            remoteLatLon = 37.78 to -122.41
        )
        assertTrue(covered is OfflineMapCoverageStatus.Covered)

        val partial = OfflineMapMetadataParser.evaluateCoverage(
            activePackage = sfPkg,
            installedPackages = listOf(sfPkg),
            localLatLon = 37.77 to -122.42,
            remoteLatLon = 40.75 to -73.98
        )
        assertTrue(partial is OfflineMapCoverageStatus.PartialCoverage)
        assertEquals("Friend's position", (partial as OfflineMapCoverageStatus.PartialCoverage).uncoveredTarget)

        val uncoveredWithHint = OfflineMapMetadataParser.evaluateCoverage(
            activePackage = sfPkg,
            installedPackages = listOf(sfPkg, nyPkg),
            localLatLon = 40.75 to -73.98,
            remoteLatLon = 40.76 to -73.97
        )
        assertTrue(uncoveredWithHint is OfflineMapCoverageStatus.AreaNotCovered)
        assertTrue((uncoveredWithHint as OfflineMapCoverageStatus.AreaNotCovered).message.contains("New York"))
    }

    private fun samplePackage(
        id: String,
        name: String = "Test Map",
        bounds: MapBounds?,
        isValid: Boolean
    ) = OfflineMapPackage(
        id = id,
        name = name,
        fileName = "$id.mbtiles",
        filePath = "/data/user/0/com.bluelink.voice/files/offline_maps/$id.mbtiles",
        format = OfflineMapFormat.MBTILES_VECTOR,
        sizeBytes = 1024L * 1024L,
        minZoom = 0,
        maxZoom = 14,
        bounds = bounds,
        attribution = "© OpenStreetMap contributors",
        isValid = isValid
    )

    private fun writeInt32LE(bytes: ByteArray, offset: Int, value: Int) {
        bytes[offset] = (value and 0xFF).toByte()
        bytes[offset + 1] = ((value ushr 8) and 0xFF).toByte()
        bytes[offset + 2] = ((value ushr 16) and 0xFF).toByte()
        bytes[offset + 3] = ((value ushr 24) and 0xFF).toByte()
    }

    private fun writeInt64LE(bytes: ByteArray, offset: Int, value: Long) {
        for (i in 0 until 8) {
            bytes[offset + i] = ((value ushr (8 * i)) and 0xFFL).toByte()
        }
    }
}
