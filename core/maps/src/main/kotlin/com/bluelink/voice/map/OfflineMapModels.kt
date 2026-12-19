package com.bluelink.voice.map

import java.util.Locale
import kotlin.math.abs

enum class MapDisplayMode(val label: String, val shortDesc: String) {
    RADAR("Radar", "Offline vector radar"),
    STREET("Street", "Offline OSM streets"),
    HYBRID("Hybrid", "OSM streets + live Find")
}

enum class OfflineMapFormat(val label: String, val extension: String) {
    MBTILES_VECTOR("MBTiles Vector", "mbtiles"),
    MBTILES_RASTER("MBTiles Raster", "mbtiles"),
    PMTILES_VECTOR("PMTiles Vector", "pmtiles"),
    PMTILES_RASTER("PMTiles Raster", "pmtiles");

    val isVector: Boolean
        get() = this == MBTILES_VECTOR || this == PMTILES_VECTOR
}

data class MapBounds(
    val west: Double,
    val south: Double,
    val east: Double,
    val north: Double
) {
    fun isValid(): Boolean {
        if (!west.isFinite() || !south.isFinite() || !east.isFinite() || !north.isFinite()) {
            return false
        }
        return west in -180.0..180.0 &&
            east in -180.0..180.0 &&
            south in -90.0..90.0 &&
            north in -90.0..90.0 &&
            west <= east &&
            south <= north
    }

    fun contains(latitude: Double, longitude: Double): Boolean {
        if (!isValid() || !latitude.isFinite() || !longitude.isFinite()) return false
        return longitude in west..east && latitude in south..north
    }

    fun centerLatLon(): Pair<Double, Double> {
        return ((south + north) / 2.0) to ((west + east) / 2.0)
    }

    fun formatSummary(): String {
        return String.format(
            Locale.US,
            "%.3f, %.3f → %.3f, %.3f",
            south,
            west,
            north,
            east
        )
    }
}

data class OfflineMapPackage(
    val id: String,
    val name: String,
    val fileName: String,
    val filePath: String,
    val format: OfflineMapFormat,
    val sizeBytes: Long,
    val minZoom: Int,
    val maxZoom: Int,
    val bounds: MapBounds?,
    val attribution: String,
    val sourceLayers: List<String> = emptyList(),
    val tileCount: Long = 0L,
    val importedAtMs: Long = System.currentTimeMillis(),
    val isValid: Boolean = true,
    val validationMessage: String? = null
) {
    val isVector: Boolean get() = format.isVector

    fun mapLibreUri(): String {
        return when (format) {
            OfflineMapFormat.MBTILES_VECTOR,
            OfflineMapFormat.MBTILES_RASTER -> "mbtiles://$filePath"
            OfflineMapFormat.PMTILES_VECTOR,
            OfflineMapFormat.PMTILES_RASTER -> "pmtiles://file://$filePath"
        }
    }
}

sealed class OfflineMapCoverageStatus {
    data object NoMapsInstalled : OfflineMapCoverageStatus()

    data class Covered(
        val activePackage: OfflineMapPackage,
        val localCovered: Boolean,
        val remoteCovered: Boolean
    ) : OfflineMapCoverageStatus()

    data class PartialCoverage(
        val activePackage: OfflineMapPackage,
        val uncoveredTarget: String
    ) : OfflineMapCoverageStatus()

    data class AreaNotCovered(
        val activePackage: OfflineMapPackage?,
        val message: String
    ) : OfflineMapCoverageStatus()
}

data class OfflineMapStorageSummary(
    val packageCount: Int = 0,
    val usedBytes: Long = 0L,
    val availableBytes: Long = 0L
)

sealed class MapImportProgress {
    data object Idle : MapImportProgress()

    data class Copying(
        val fileName: String,
        val progress: Float,
        val bytesCopied: Long,
        val totalBytes: Long
    ) : MapImportProgress()

    data class Validating(val fileName: String) : MapImportProgress()

    data class Success(val mapPackage: OfflineMapPackage) : MapImportProgress()

    data class Error(val fileName: String, val reason: String) : MapImportProgress()
}

data class PmTilesHeaderInfo(
    val specVersion: Int,
    val format: OfflineMapFormat,
    val minZoom: Int,
    val maxZoom: Int,
    val bounds: MapBounds?,
    val addressedTileCount: Long
)

object OfflineMapMetadataParser {

    private val SQLITE_MAGIC = "SQLite format 3\u0000".encodeToByteArray()
    private val PMTILES_MAGIC = "PMTiles".encodeToByteArray()
    private val VECTOR_LAYER_ID_REGEX = Regex(""""id"\s*:\s*"([^"]+)"""")

    fun isSqliteHeader(header: ByteArray): Boolean {
        if (header.size < SQLITE_MAGIC.size) return false
        for (i in SQLITE_MAGIC.indices) {
            if (header[i] != SQLITE_MAGIC[i]) return false
        }
        return true
    }

    fun isPmTilesHeader(header: ByteArray): Boolean {
        if (header.size < PMTILES_MAGIC.size) return false
        for (i in PMTILES_MAGIC.indices) {
            if (header[i] != PMTILES_MAGIC[i]) return false
        }
        return true
    }

    fun parseBoundsCsv(raw: String?): MapBounds? {
        if (raw.isNullOrBlank()) return null
        val parts = raw.split(',').mapNotNull { it.trim().toDoubleOrNull() }
        if (parts.size != 4) return null
        val bounds = MapBounds(
            west = parts[0],
            south = parts[1],
            east = parts[2],
            north = parts[3]
        )
        return bounds.takeIf { it.isValid() }
    }

    fun parseVectorLayersFromTileJson(jsonString: String?): List<String> {
        if (jsonString.isNullOrBlank()) return emptyList()
        val vectorLayersIndex = jsonString.indexOf("\"vector_layers\"")
        if (vectorLayersIndex < 0) return emptyList()
        val arrayStart = jsonString.indexOf('[', vectorLayersIndex)
        if (arrayStart < 0) return emptyList()
        // Scan bracket depth to isolate the vector_layers array cleanly
        var depth = 0
        var inQuotes = false
        var escaped = false
        var arrayEnd = -1
        for (i in arrayStart until jsonString.length) {
            val c = jsonString[i]
            if (escaped) {
                escaped = false
                continue
            }
            if (c == '\\') {
                escaped = true
                continue
            }
            if (c == '"') {
                inQuotes = !inQuotes
                continue
            }
            if (!inQuotes) {
                if (c == '[') depth++
                else if (c == ']') {
                    depth--
                    if (depth == 0) {
                        arrayEnd = i
                        break
                    }
                }
            }
        }
        if (arrayEnd <= arrayStart) return emptyList()
        val slice = jsonString.substring(arrayStart, arrayEnd + 1)
        return VECTOR_LAYER_ID_REGEX.findAll(slice)
            .map { it.groupValues[1].trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .toList()
    }

    /**
     * Parses a PMTiles v3 127-byte header according to the Protomaps PMTiles v3 specification.
     */
    fun parsePmTilesHeader(header: ByteArray): PmTilesHeaderInfo? {
        if (!isPmTilesHeader(header) || header.size < 127) return null
        val version = header[7].toInt() and 0xFF
        if (version != 3) {
            return PmTilesHeaderInfo(
                specVersion = version,
                format = OfflineMapFormat.PMTILES_VECTOR,
                minZoom = 0,
                maxZoom = 14,
                bounds = null,
                addressedTileCount = 0L
            )
        }
        val tileType = header[97].toInt() and 0xFF
        val format = when (tileType) {
            1 -> OfflineMapFormat.PMTILES_VECTOR
            else -> OfflineMapFormat.PMTILES_RASTER
        }
        val minZoom = (header[98].toInt() and 0xFF).coerceIn(0, 24)
        val maxZoom = (header[99].toInt() and 0xFF).coerceIn(minZoom, 24)
        val west = readInt32LE(header, 100) / 10_000_000.0
        val south = readInt32LE(header, 104) / 10_000_000.0
        val east = readInt32LE(header, 108) / 10_000_000.0
        val north = readInt32LE(header, 112) / 10_000_000.0
        val candidateBounds = MapBounds(west, south, east, north)
        val bounds = candidateBounds.takeIf {
            it.isValid() && !(abs(west) < 1e-9 && abs(south) < 1e-9 && abs(east) < 1e-9 && abs(north) < 1e-9)
        }
        val tileCount = readInt64LE(header, 64).coerceAtLeast(0L)
        return PmTilesHeaderInfo(
            specVersion = version,
            format = format,
            minZoom = minZoom,
            maxZoom = maxZoom,
            bounds = bounds,
            addressedTileCount = tileCount
        )
    }

    fun resolveDefaultMapMode(
        installedPackages: List<OfflineMapPackage>,
        selectedPackage: OfflineMapPackage?
    ): MapDisplayMode {
        val hasValid = (selectedPackage?.isValid == true) || installedPackages.any { it.isValid }
        return if (hasValid) MapDisplayMode.HYBRID else MapDisplayMode.RADAR
    }

    fun evaluateCoverage(
        activePackage: OfflineMapPackage?,
        installedPackages: List<OfflineMapPackage>,
        localLatLon: Pair<Double, Double>?,
        remoteLatLon: Pair<Double, Double>?
    ): OfflineMapCoverageStatus {
        val validPackages = installedPackages.filter { it.isValid }
        if (validPackages.isEmpty()) {
            return OfflineMapCoverageStatus.NoMapsInstalled
        }
        val pkg = activePackage?.takeIf { it.isValid } ?: validPackages.first()
        val bounds = pkg.bounds
            ?: return OfflineMapCoverageStatus.Covered(
                activePackage = pkg,
                localCovered = true,
                remoteCovered = true
            )

        if (localLatLon == null && remoteLatLon == null) {
            return OfflineMapCoverageStatus.Covered(
                activePackage = pkg,
                localCovered = true,
                remoteCovered = true
            )
        }

        val localOk = localLatLon?.let { (lat, lon) -> bounds.contains(lat, lon) } ?: true
        val remoteOk = remoteLatLon?.let { (lat, lon) -> bounds.contains(lat, lon) } ?: true

        return when {
            localOk && remoteOk -> OfflineMapCoverageStatus.Covered(
                activePackage = pkg,
                localCovered = localLatLon != null,
                remoteCovered = remoteLatLon != null
            )
            !localOk && !remoteOk -> {
                val matchingOther = validPackages.firstOrNull { other ->
                    other.id != pkg.id &&
                        other.bounds != null &&
                        localLatLon != null &&
                        other.bounds.contains(localLatLon.first, localLatLon.second)
                }
                val hint = if (matchingOther != null) {
                    "Current area is outside \"${pkg.name}\". Switch to \"${matchingOther.name}\" in Offline Maps."
                } else {
                    "Your location and friend are outside \"${pkg.name}\" coverage."
                }
                OfflineMapCoverageStatus.AreaNotCovered(pkg, hint)
            }
            !localOk -> OfflineMapCoverageStatus.PartialCoverage(pkg, "Your position")
            else -> OfflineMapCoverageStatus.PartialCoverage(pkg, "Friend's position")
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 0L) return "0 B"
        return when {
            bytes < 1024L -> "$bytes B"
            bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
            bytes < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
            else -> String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
        }
    }

    private fun readInt32LE(bytes: ByteArray, offset: Int): Int {
        return (bytes[offset].toInt() and 0xFF) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 3].toInt() and 0xFF) shl 24)
    }

    private fun readInt64LE(bytes: ByteArray, offset: Int): Long {
        var value = 0L
        for (i in 0 until 8) {
            value = value or ((bytes[offset + i].toLong() and 0xFFL) shl (8 * i))
        }
        return value
    }
}
