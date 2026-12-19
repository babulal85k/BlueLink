package com.bluelink.voice.find.map

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.os.StatFs
import android.provider.OpenableColumns
import com.bluelink.voice.map.MapBounds
import com.bluelink.voice.map.MapImportProgress
import com.bluelink.voice.map.OfflineMapFormat
import com.bluelink.voice.map.OfflineMapMetadataParser
import com.bluelink.voice.map.OfflineMapPackage
import com.bluelink.voice.map.OfflineMapStorageSummary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID

/**
 * Manages locally stored offline OpenStreetMap packages (.mbtiles and .pmtiles)
 * in app-private storage (`filesDir/offline_maps/`), with zero automatic network downloads.
 */
class OfflineMapRepository private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val mapsDir = File(appContext.filesDir, "offline_maps").apply { mkdirs() }
    private val indexFile = File(mapsDir, "packages_index.json")
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _packages = MutableStateFlow<List<OfflineMapPackage>>(emptyList())
    val packages: StateFlow<List<OfflineMapPackage>> = _packages.asStateFlow()

    private val _activePackageId = MutableStateFlow<String?>(prefs.getString(KEY_ACTIVE_PACKAGE_ID, null))
    val activePackageId: StateFlow<String?> = _activePackageId.asStateFlow()

    private val _storageSummary = MutableStateFlow(computeStorageSummary(emptyList()))
    val storageSummary: StateFlow<OfflineMapStorageSummary> = _storageSummary.asStateFlow()

    private val _importProgress = MutableStateFlow<MapImportProgress>(MapImportProgress.Idle)
    val importProgress: StateFlow<MapImportProgress> = _importProgress.asStateFlow()

    init {
        loadPersistedPackages()
    }

    fun getActivePackage(): OfflineMapPackage? {
        val list = _packages.value
        val activeId = _activePackageId.value
        return list.firstOrNull { it.id == activeId && it.isValid }
            ?: list.firstOrNull { it.isValid }
    }

    fun selectPackage(packageId: String) {
        val target = _packages.value.firstOrNull { it.id == packageId && it.isValid } ?: return
        _activePackageId.value = target.id
        prefs.edit().putString(KEY_ACTIVE_PACKAGE_ID, target.id).apply()
    }

    fun clearImportStatus() {
        _importProgress.value = MapImportProgress.Idle
    }

    fun importFromUri(uri: Uri, replacePackageId: String? = null) {
        scope.launch {
            val displayName = queryDisplayName(uri) ?: "offline-map-${System.currentTimeMillis()}"
            val expectedSize = queryFileSize(uri)
            val tempFile = File(mapsDir, "import_tmp_${UUID.randomUUID()}.tmp")

            try {
                _importProgress.value = MapImportProgress.Copying(
                    fileName = displayName,
                    progress = 0f,
                    bytesCopied = 0L,
                    totalBytes = expectedSize
                )

                val inputStream = appContext.contentResolver.openInputStream(uri)
                    ?: throw IllegalStateException("Unable to open selected file from device storage.")

                var totalCopied = 0L
                inputStream.use { input ->
                    FileOutputStream(tempFile).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var lastProgressEmit = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            totalCopied += read
                            val now = System.currentTimeMillis()
                            if (now - lastProgressEmit >= 80L) {
                                lastProgressEmit = now
                                val fraction = if (expectedSize > 0L) {
                                    (totalCopied.toFloat() / expectedSize.toFloat()).coerceIn(0f, 0.99f)
                                } else {
                                    0f
                                }
                                _importProgress.value = MapImportProgress.Copying(
                                    fileName = displayName,
                                    progress = fraction,
                                    bytesCopied = totalCopied,
                                    totalBytes = expectedSize
                                )
                            }
                        }
                        output.flush()
                    }
                }

                if (totalCopied < 32L) {
                    tempFile.delete()
                    _importProgress.value = MapImportProgress.Error(
                        fileName = displayName,
                        reason = "Selected file is empty or too small to be a valid offline map."
                    )
                    return@launch
                }

                _importProgress.value = MapImportProgress.Validating(displayName)

                val packageId = UUID.randomUUID().toString()
                val validatedDraft = validatePackageFile(
                    file = tempFile,
                    id = packageId,
                    originalFileName = displayName,
                    sizeBytes = totalCopied
                )

                if (!validatedDraft.isValid) {
                    tempFile.delete()
                    _importProgress.value = MapImportProgress.Error(
                        fileName = displayName,
                        reason = validatedDraft.validationMessage ?: "Unsupported or corrupt map package."
                    )
                    return@launch
                }

                // Store with unique filename so MapLibre never reads an overwritten active file in-place
                val safeExt = validatedDraft.format.extension
                val finalFile = File(mapsDir, "map_${packageId}.$safeExt")
                if (!tempFile.renameTo(finalFile)) {
                    tempFile.copyTo(finalFile, overwrite = true)
                    tempFile.delete()
                }

                val finalPackage = validatedDraft.copy(
                    filePath = finalFile.absolutePath,
                    sizeBytes = finalFile.length()
                )

                val oldPackage = replacePackageId?.let { oldId ->
                    _packages.value.firstOrNull { it.id == oldId }
                }

                val updatedList = buildList {
                    add(finalPackage)
                    _packages.value.forEach { existing ->
                        if (existing.id != replacePackageId) {
                            add(existing)
                        }
                    }
                }

                _packages.value = updatedList
                if (replacePackageId == null || _activePackageId.value == replacePackageId || _activePackageId.value == null) {
                    _activePackageId.value = finalPackage.id
                    prefs.edit().putString(KEY_ACTIVE_PACKAGE_ID, finalPackage.id).apply()
                }
                persistPackagesLocked(updatedList)
                _storageSummary.value = computeStorageSummary(updatedList)

                // Delete replaced file after active state moved to the new file
                oldPackage?.let { old ->
                    runCatching { File(old.filePath).delete() }
                }

                _importProgress.value = MapImportProgress.Success(finalPackage)
            } catch (e: SecurityException) {
                tempFile.delete()
                _importProgress.value = MapImportProgress.Error(
                    fileName = displayName,
                    reason = "Storage permission denied for selected file."
                )
            } catch (e: Exception) {
                tempFile.delete()
                _importProgress.value = MapImportProgress.Error(
                    fileName = displayName,
                    reason = e.message ?: "Failed to import offline map package."
                )
            }
        }
    }

    fun verifyPackage(packageId: String, onComplete: (Boolean, String) -> Unit = { _, _ -> }) {
        scope.launch {
            val target = _packages.value.firstOrNull { it.id == packageId }
            if (target == null) {
                onComplete(false, "Map package no longer exists.")
                return@launch
            }
            val file = File(target.filePath)
            if (!file.exists() || !file.isFile || file.length() < 32L) {
                val updated = _packages.value.map {
                    if (it.id == packageId) {
                        it.copy(isValid = false, validationMessage = "Package file missing on disk.")
                    } else {
                        it
                    }
                }
                _packages.value = updated
                persistPackagesLocked(updated)
                _storageSummary.value = computeStorageSummary(updated)
                onComplete(false, "\"${target.name}\" file is missing or empty.")
                return@launch
            }

            val revalidated = validatePackageFile(
                file = file,
                id = target.id,
                originalFileName = target.fileName,
                sizeBytes = file.length()
            ).copy(importedAtMs = target.importedAtMs)

            val updated = _packages.value.map {
                if (it.id == packageId) revalidated else it
            }
            _packages.value = updated
            persistPackagesLocked(updated)
            _storageSummary.value = computeStorageSummary(updated)

            if (revalidated.isValid) {
                onComplete(true, "Verified \"${revalidated.name}\" (${revalidated.tileCount} tiles).")
            } else {
                onComplete(false, revalidated.validationMessage ?: "Validation failed.")
            }
        }
    }

    fun deletePackage(packageId: String) {
        scope.launch {
            val target = _packages.value.firstOrNull { it.id == packageId } ?: return@launch
            val updated = _packages.value.filterNot { it.id == packageId }
            _packages.value = updated

            if (_activePackageId.value == packageId) {
                val nextActive = updated.firstOrNull { it.isValid }?.id
                _activePackageId.value = nextActive
                prefs.edit().putString(KEY_ACTIVE_PACKAGE_ID, nextActive).apply()
            }

            persistPackagesLocked(updated)
            runCatching { File(target.filePath).delete() }
            _storageSummary.value = computeStorageSummary(updated)
        }
    }

    private fun loadPersistedPackages() {
        scope.launch {
            val loaded = readIndexFile().map { pkg ->
                val file = File(pkg.filePath)
                if (!file.exists() || file.length() < 32L) {
                    pkg.copy(isValid = false, validationMessage = "Map file missing from storage.")
                } else {
                    pkg.copy(sizeBytes = file.length())
                }
            }
            _packages.value = loaded

            val currentActive = _activePackageId.value
            if (currentActive == null || loaded.none { it.id == currentActive && it.isValid }) {
                val fallback = loaded.firstOrNull { it.isValid }?.id
                _activePackageId.value = fallback
                prefs.edit().putString(KEY_ACTIVE_PACKAGE_ID, fallback).apply()
            }
            _storageSummary.value = computeStorageSummary(loaded)
        }
    }

    private fun validatePackageFile(
        file: File,
        id: String,
        originalFileName: String,
        sizeBytes: Long
    ): OfflineMapPackage {
        val header = ByteArray(128)
        val headerRead = FileInputStream(file).use { it.read(header) }
        val headerSlice = if (headerRead > 0) header.copyOf(headerRead) else ByteArray(0)

        return when {
            OfflineMapMetadataParser.isSqliteHeader(headerSlice) -> {
                validateMbTiles(file, id, originalFileName, sizeBytes)
            }
            OfflineMapMetadataParser.isPmTilesHeader(headerSlice) -> {
                validatePmTiles(file, headerSlice, id, originalFileName, sizeBytes)
            }
            else -> {
                OfflineMapPackage(
                    id = id,
                    name = originalFileName,
                    fileName = originalFileName,
                    filePath = file.absolutePath,
                    format = OfflineMapFormat.MBTILES_VECTOR,
                    sizeBytes = sizeBytes,
                    minZoom = 0,
                    maxZoom = 14,
                    bounds = null,
                    attribution = DEFAULT_OSM_ATTRIBUTION,
                    isValid = false,
                    validationMessage = "Unsupported file format. Only valid .mbtiles (SQLite) and .pmtiles packages are supported."
                )
            }
        }
    }

    private fun validateMbTiles(
        file: File,
        id: String,
        originalFileName: String,
        sizeBytes: Long
    ): OfflineMapPackage {
        var db: SQLiteDatabase? = null
        try {
            db = SQLiteDatabase.openDatabase(
                file.absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS
            )

            // Verify tiles table exists
            val hasTilesTable = db.rawQuery(
                "SELECT name FROM sqlite_master WHERE type IN ('table','view') AND name='tiles'",
                null
            ).use { cursor -> cursor.moveToFirst() }

            if (!hasTilesTable) {
                return invalidPackage(
                    id,
                    originalFileName,
                    file.absolutePath,
                    OfflineMapFormat.MBTILES_VECTOR,
                    sizeBytes,
                    "Invalid MBTiles archive: missing 'tiles' table."
                )
            }

            val tileCount = db.rawQuery("SELECT COUNT(*) FROM tiles", null).use { cursor ->
                if (cursor.moveToFirst()) cursor.getLong(0) else 0L
            }
            if (tileCount <= 0L) {
                return invalidPackage(
                    id,
                    originalFileName,
                    file.absolutePath,
                    OfflineMapFormat.MBTILES_VECTOR,
                    sizeBytes,
                    "MBTiles package contains 0 map tiles."
                )
            }

            val metadata = mutableMapOf<String, String>()
            val hasMetadataTable = db.rawQuery(
                "SELECT name FROM sqlite_master WHERE type IN ('table','view') AND name='metadata'",
                null
            ).use { cursor -> cursor.moveToFirst() }

            if (hasMetadataTable) {
                db.rawQuery("SELECT name, value FROM metadata", null).use { cursor ->
                    while (cursor.moveToNext()) {
                        val key = cursor.getString(0)?.lowercase()?.trim() ?: continue
                        val value = cursor.getString(1)?.trim() ?: ""
                        metadata[key] = value
                    }
                }
            }

            val rawFormat = metadata["format"]?.lowercase()?.trim().orEmpty()
            var detectedFormat = when (rawFormat) {
                "pbf", "mvt" -> OfflineMapFormat.MBTILES_VECTOR
                "png", "jpg", "jpeg", "webp" -> OfflineMapFormat.MBTILES_RASTER
                else -> null
            }

            if (detectedFormat == null) {
                val sampleTile = db.rawQuery("SELECT tile_data FROM tiles LIMIT 1", null).use { cursor ->
                    if (cursor.moveToFirst()) cursor.getBlob(0) else null
                }
                detectedFormat = detectFormatFromTileBytes(sampleTile)
            }

            val packageName = metadata["name"]?.takeIf { it.isNotBlank() }
                ?: originalFileName.substringBeforeLast('.')
            val minZoom = metadata["minzoom"]?.toIntOrNull()?.coerceIn(0, 22) ?: 0
            val maxZoom = metadata["maxzoom"]?.toIntOrNull()?.coerceIn(minZoom, 22) ?: 14
            val bounds = OfflineMapMetadataParser.parseBoundsCsv(metadata["bounds"])
            val attribution = sanitizeAttribution(metadata["attribution"])
            val sourceLayers = OfflineMapMetadataParser.parseVectorLayersFromTileJson(metadata["json"])

            return OfflineMapPackage(
                id = id,
                name = packageName,
                fileName = originalFileName,
                filePath = file.absolutePath,
                format = detectedFormat,
                sizeBytes = sizeBytes,
                minZoom = minZoom,
                maxZoom = maxZoom,
                bounds = bounds,
                attribution = attribution,
                sourceLayers = sourceLayers,
                tileCount = tileCount,
                importedAtMs = System.currentTimeMillis(),
                isValid = true
            )
        } catch (e: Exception) {
            return invalidPackage(
                id,
                originalFileName,
                file.absolutePath,
                OfflineMapFormat.MBTILES_VECTOR,
                sizeBytes,
                "Failed to read MBTiles database: ${e.message ?: "corrupt SQLite file"}"
            )
        } finally {
            runCatching { db?.close() }
        }
    }

    private fun validatePmTiles(
        file: File,
        headerBytes: ByteArray,
        id: String,
        originalFileName: String,
        sizeBytes: Long
    ): OfflineMapPackage {
        val parsed = OfflineMapMetadataParser.parsePmTilesHeader(headerBytes)
            ?: return invalidPackage(
                id,
                originalFileName,
                file.absolutePath,
                OfflineMapFormat.PMTILES_VECTOR,
                sizeBytes,
                "Corrupt or truncated PMTiles header."
            )

        if (parsed.specVersion != 3) {
            return invalidPackage(
                id,
                originalFileName,
                file.absolutePath,
                OfflineMapFormat.PMTILES_VECTOR,
                sizeBytes,
                "Unsupported PMTiles spec v${parsed.specVersion}. Only PMTiles v3 packages are supported."
            )
        }

        if (parsed.addressedTileCount <= 0L && sizeBytes < 512L) {
            return invalidPackage(
                id,
                originalFileName,
                file.absolutePath,
                parsed.format,
                sizeBytes,
                "PMTiles package appears to contain no tiles."
            )
        }

        return OfflineMapPackage(
            id = id,
            name = originalFileName.substringBeforeLast('.'),
            fileName = originalFileName,
            filePath = file.absolutePath,
            format = parsed.format,
            sizeBytes = sizeBytes,
            minZoom = parsed.minZoom,
            maxZoom = parsed.maxZoom,
            bounds = parsed.bounds,
            attribution = DEFAULT_OSM_ATTRIBUTION,
            sourceLayers = emptyList(),
            tileCount = parsed.addressedTileCount,
            importedAtMs = System.currentTimeMillis(),
            isValid = true
        )
    }

    private fun detectFormatFromTileBytes(bytes: ByteArray?): OfflineMapFormat {
        if (bytes == null || bytes.size < 4) return OfflineMapFormat.MBTILES_VECTOR
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF
        val b2 = bytes[2].toInt() and 0xFF
        val b3 = bytes[3].toInt() and 0xFF
        // PNG: 89 50 4E 47
        if (b0 == 0x89 && b1 == 0x50 && b2 == 0x4E && b3 == 0x47) {
            return OfflineMapFormat.MBTILES_RASTER
        }
        // JPEG: FF D8 FF
        if (b0 == 0xFF && b1 == 0xD8 && b2 == 0xFF) {
            return OfflineMapFormat.MBTILES_RASTER
        }
        // WEBP: RIFF
        if (b0 == 0x52 && b1 == 0x49 && b2 == 0x46 && b3 == 0x46) {
            return OfflineMapFormat.MBTILES_RASTER
        }
        return OfflineMapFormat.MBTILES_VECTOR
    }

    private fun sanitizeAttribution(raw: String?): String {
        val cleaned = raw
            ?.replace(Regex("<[^>]*>"), " ")
            ?.replace("&copy;", "©")
            ?.replace(Regex("\\s+"), " ")
            ?.trim()
            .orEmpty()
        return when {
            cleaned.isEmpty() -> DEFAULT_OSM_ATTRIBUTION
            cleaned.contains("OpenStreetMap", ignoreCase = true) -> cleaned
            else -> "$cleaned • $DEFAULT_OSM_ATTRIBUTION"
        }
    }

    private fun invalidPackage(
        id: String,
        originalFileName: String,
        filePath: String,
        format: OfflineMapFormat,
        sizeBytes: Long,
        message: String
    ): OfflineMapPackage {
        return OfflineMapPackage(
            id = id,
            name = originalFileName,
            fileName = originalFileName,
            filePath = filePath,
            format = format,
            sizeBytes = sizeBytes,
            minZoom = 0,
            maxZoom = 14,
            bounds = null,
            attribution = DEFAULT_OSM_ATTRIBUTION,
            isValid = false,
            validationMessage = message
        )
    }

    private fun computeStorageSummary(packages: List<OfflineMapPackage>): OfflineMapStorageSummary {
        val used = packages.sumOf { pkg ->
            val f = File(pkg.filePath)
            if (f.exists()) f.length() else 0L
        }
        val available = runCatching { StatFs(mapsDir.absolutePath).availableBytes }.getOrDefault(0L)
        return OfflineMapStorageSummary(
            packageCount = packages.size,
            usedBytes = used,
            availableBytes = available
        )
    }

    private fun queryDisplayName(uri: Uri): String? {
        runCatching {
            appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) return cursor.getString(idx)
                    }
                }
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }

    private fun queryFileSize(uri: Uri): Long {
        runCatching {
            appContext.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (idx >= 0 && !cursor.isNull(idx)) return cursor.getLong(idx)
                    }
                }
        }
        return -1L
    }

    @Synchronized
    private fun persistPackagesLocked(packages: List<OfflineMapPackage>) {
        val arr = JSONArray()
        packages.forEach { pkg ->
            val obj = JSONObject().apply {
                put("id", pkg.id)
                put("name", pkg.name)
                put("fileName", pkg.fileName)
                put("filePath", pkg.filePath)
                put("format", pkg.format.name)
                put("sizeBytes", pkg.sizeBytes)
                put("minZoom", pkg.minZoom)
                put("maxZoom", pkg.maxZoom)
                put("attribution", pkg.attribution)
                put("tileCount", pkg.tileCount)
                put("importedAtMs", pkg.importedAtMs)
                put("isValid", pkg.isValid)
                pkg.validationMessage?.let { put("validationMessage", it) }
                pkg.bounds?.let { b ->
                    put("bounds", JSONObject().apply {
                        put("west", b.west)
                        put("south", b.south)
                        put("east", b.east)
                        put("north", b.north)
                    })
                }
                put("sourceLayers", JSONArray(pkg.sourceLayers))
            }
            arr.put(obj)
        }
        indexFile.writeText(arr.toString())
    }

    @Synchronized
    private fun readIndexFile(): List<OfflineMapPackage> {
        if (!indexFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(indexFile.readText())
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val format = runCatching {
                        OfflineMapFormat.valueOf(obj.getString("format"))
                    }.getOrDefault(OfflineMapFormat.MBTILES_VECTOR)

                    val boundsObj = obj.optJSONObject("bounds")
                    val bounds = if (boundsObj != null) {
                        MapBounds(
                            west = boundsObj.getDouble("west"),
                            south = boundsObj.getDouble("south"),
                            east = boundsObj.getDouble("east"),
                            north = boundsObj.getDouble("north")
                        ).takeIf { it.isValid() }
                    } else null

                    val layersArr = obj.optJSONArray("sourceLayers")
                    val layers = buildList {
                        if (layersArr != null) {
                            for (j in 0 until layersArr.length()) {
                                val layer = layersArr.optString(j)
                                if (layer.isNotBlank()) add(layer)
                            }
                        }
                    }

                    add(
                        OfflineMapPackage(
                            id = obj.getString("id"),
                            name = obj.getString("name"),
                            fileName = obj.getString("fileName"),
                            filePath = obj.getString("filePath"),
                            format = format,
                            sizeBytes = obj.optLong("sizeBytes", 0L),
                            minZoom = obj.optInt("minZoom", 0),
                            maxZoom = obj.optInt("maxZoom", 14),
                            bounds = bounds,
                            attribution = obj.optString("attribution", DEFAULT_OSM_ATTRIBUTION),
                            sourceLayers = layers,
                            tileCount = obj.optLong("tileCount", 0L),
                            importedAtMs = obj.optLong("importedAtMs", 0L),
                            isValid = obj.optBoolean("isValid", true),
                            validationMessage = obj.optString("validationMessage", "").takeIf { it.isNotBlank() }
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    companion object {
        const val DEFAULT_OSM_ATTRIBUTION = "© OpenStreetMap contributors (ODbL)"
        private const val PREFS_NAME = "bluelink_offline_maps_prefs"
        private const val KEY_ACTIVE_PACKAGE_ID = "active_package_id"

        @Volatile
        private var instance: OfflineMapRepository? = null

        fun getInstance(context: Context): OfflineMapRepository {
            return instance ?: synchronized(this) {
                instance ?: OfflineMapRepository(context).also { instance = it }
            }
        }
    }
}
