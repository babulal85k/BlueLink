package com.bluelink.voice.pro.find

import android.content.Context
import com.bluelink.voice.location.BearingCalculator
import com.bluelink.voice.location.DistanceCalculator
import com.bluelink.voice.security.AuthorizedDeviceKeyValueStore
import com.bluelink.voice.security.SharedPreferencesAuthorizedDeviceStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

data class TrustedContactGroup(
    val id: String,
    val name: String,
    val memberAddresses: Set<String>,
    val proximityRadiusMeters: Float = 150f,
    val createdAtMs: Long = System.currentTimeMillis()
)

enum class SavedLocationCategory(val label: String) {
    MEETING_POINT("Meeting Point"),
    CAMP("Camp / Base"),
    PARKING("Parking"),
    HOME("Home"),
    CUSTOM("Saved Pin")
}

data class SavedLocation(
    val id: String,
    val label: String,
    val category: SavedLocationCategory,
    val latitude: Double,
    val longitude: Double,
    val note: String = "",
    val savedAtMs: Long = System.currentTimeMillis()
) {
    fun distanceAndBearingFrom(lat: Double, lon: Double): Pair<Double, Double> {
        val dist = DistanceCalculator.calculateDistanceMeters(lat, lon, latitude, longitude)
        val bearing = BearingCalculator.calculateDestinationDirection(lat, lon, latitude, longitude)
        return dist to bearing
    }
}

data class LocationHistoryEntry(
    val id: String,
    val subjectAddress: String,
    val subjectName: String,
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
    val timestampMs: Long
)

enum class ProximityTriggerType {
    ON_APPROACH,
    ON_SEPARATION
}

data class ProximityAlertRule(
    val id: String,
    val targetLabel: String,
    val targetAddress: String?,
    val radiusMeters: Float,
    val triggerType: ProximityTriggerType,
    val enabled: Boolean = true,
    val cooldownMs: Long = 30_000L,
    val lastTriggeredAtMs: Long = 0L
)

enum class CoordinateFormat {
    DECIMAL_DEGREES,
    DMS
}

data class ProOfflineMapControls(
    val showSavedLocations: Boolean = true,
    val showHistoryBreadcrumbs: Boolean = true,
    val showProximityRadiusRing: Boolean = true,
    val autoRotateToCompass: Boolean = false,
    val coordinateFormat: CoordinateFormat = CoordinateFormat.DECIMAL_DEGREES
)

data class ProFindState(
    val contactGroups: List<TrustedContactGroup> = emptyList(),
    val savedLocations: List<SavedLocation> = emptyList(),
    val proximityRules: List<ProximityAlertRule> = emptyList(),
    val locationHistory: List<LocationHistoryEntry> = emptyList(),
    val isHistoryConsentEnabled: Boolean = false,
    val mapControls: ProOfflineMapControls = ProOfflineMapControls()
)

/**
 * Manages BlueLink Pro advanced Find Friends features strictly offline:
 * - Trusted contact groups
 * - Custom proximity alert rules
 * - Saved offline waypoints / locations
 * - Opt-in locally stored location history with granular & full user deletion
 * - Enhanced offline map HUD & overlay controls
 */
class ProFindManager(
    private val store: AuthorizedDeviceKeyValueStore,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    constructor(context: Context) : this(
        store = SharedPreferencesAuthorizedDeviceStore(
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        )
    )

    private val _state = MutableStateFlow(loadInitialState())
    val state: StateFlow<ProFindState> = _state.asStateFlow()

    // --- Trusted Contact Groups ---

    @Synchronized
    fun createContactGroup(
        name: String,
        memberAddresses: Set<String> = emptySet(),
        proximityRadiusMeters: Float = 150f
    ): TrustedContactGroup {
        val cleanName = name.trim().ifBlank { "Trusted Group" }
        val group = TrustedContactGroup(
            id = "grp_${UUID.randomUUID().toString().take(8)}",
            name = cleanName,
            memberAddresses = memberAddresses.map { it.trim().uppercase() }.filter { it.isNotBlank() }.toSet(),
            proximityRadiusMeters = proximityRadiusMeters.coerceIn(10f, 5_000f),
            createdAtMs = clock()
        )
        val updated = _state.value.contactGroups + group
        persistGroups(updated)
        _state.value = _state.value.copy(contactGroups = updated)
        return group
    }

    @Synchronized
    fun updateGroupMembership(groupId: String, address: String, isMember: Boolean) {
        val norm = address.trim().uppercase()
        if (norm.isBlank()) return
        val updated = _state.value.contactGroups.map { grp ->
            if (grp.id == groupId) {
                val members = if (isMember) grp.memberAddresses + norm else grp.memberAddresses - norm
                grp.copy(memberAddresses = members)
            } else grp
        }
        persistGroups(updated)
        _state.value = _state.value.copy(contactGroups = updated)
    }

    @Synchronized
    fun deleteContactGroup(groupId: String) {
        val updated = _state.value.contactGroups.filterNot { it.id == groupId }
        persistGroups(updated)
        _state.value = _state.value.copy(contactGroups = updated)
    }

    // --- Saved Locations ---

    @Synchronized
    fun saveLocation(
        label: String,
        latitude: Double,
        longitude: Double,
        category: SavedLocationCategory = SavedLocationCategory.CUSTOM,
        note: String = ""
    ): SavedLocation {
        val loc = SavedLocation(
            id = "loc_${UUID.randomUUID().toString().take(8)}",
            label = label.trim().ifBlank { category.label },
            category = category,
            latitude = latitude,
            longitude = longitude,
            note = note.trim(),
            savedAtMs = clock()
        )
        val updated = listOf(loc) + _state.value.savedLocations
        persistLocations(updated)
        _state.value = _state.value.copy(savedLocations = updated)
        return loc
    }

    @Synchronized
    fun deleteSavedLocation(locationId: String) {
        val updated = _state.value.savedLocations.filterNot { it.id == locationId }
        persistLocations(updated)
        _state.value = _state.value.copy(savedLocations = updated)
    }

    // --- Proximity Alert Rules ---

    @Synchronized
    fun addProximityRule(
        targetLabel: String,
        targetAddress: String?,
        radiusMeters: Float,
        triggerType: ProximityTriggerType
    ): ProximityAlertRule {
        val rule = ProximityAlertRule(
            id = "prox_${UUID.randomUUID().toString().take(8)}",
            targetLabel = targetLabel.trim().ifBlank { "All Trusted Peers" },
            targetAddress = targetAddress?.trim()?.uppercase()?.takeIf { it.isNotBlank() },
            radiusMeters = radiusMeters.coerceIn(10f, 5_000f),
            triggerType = triggerType,
            enabled = true
        )
        val updated = _state.value.proximityRules + rule
        persistProximityRules(updated)
        _state.value = _state.value.copy(proximityRules = updated)
        return rule
    }

    @Synchronized
    fun deleteProximityRule(ruleId: String) {
        val updated = _state.value.proximityRules.filterNot { it.id == ruleId }
        persistProximityRules(updated)
        _state.value = _state.value.copy(proximityRules = updated)
    }

    /**
     * Evaluates active proximity rules for [peerAddress] at [distanceMeters] and returns any rules
     * triggered right now (respecting cooldown intervals).
     */
    @Synchronized
    fun evaluateProximityAlerts(
        peerAddress: String,
        distanceMeters: Double
    ): List<ProximityAlertRule> {
        val norm = peerAddress.trim().uppercase()
        val now = clock()
        val triggered = mutableListOf<ProximityAlertRule>()
        val updated = _state.value.proximityRules.map { rule ->
            if (!rule.enabled) return@map rule
            if (rule.targetAddress != null && rule.targetAddress != norm) return@map rule
            if (now - rule.lastTriggeredAtMs < rule.cooldownMs) return@map rule

            val matches = when (rule.triggerType) {
                ProximityTriggerType.ON_APPROACH -> distanceMeters <= rule.radiusMeters
                ProximityTriggerType.ON_SEPARATION -> distanceMeters >= rule.radiusMeters
            }
            if (matches) {
                val fired = rule.copy(lastTriggeredAtMs = now)
                triggered.add(fired)
                fired
            } else {
                rule
            }
        }
        if (triggered.isNotEmpty()) {
            persistProximityRules(updated)
            _state.value = _state.value.copy(proximityRules = updated)
        }
        return triggered
    }

    // --- Opt-In Local Location History ---

    @Synchronized
    fun setHistoryConsentEnabled(enabled: Boolean) {
        store.putString(KEY_HISTORY_CONSENT, enabled.toString())
        _state.value = _state.value.copy(isHistoryConsentEnabled = enabled)
    }

    /**
     * Records a local location breadcrumb ONLY if the user has explicitly opted in to local
     * location history. Returns false when consent is disabled.
     */
    @Synchronized
    fun recordLocationBreadcrumb(
        subjectAddress: String,
        subjectName: String,
        latitude: Double,
        longitude: Double,
        accuracyMeters: Float
    ): Boolean {
        if (!_state.value.isHistoryConsentEnabled) return false
        val entry = LocationHistoryEntry(
            id = "hist_${UUID.randomUUID().toString().take(8)}",
            subjectAddress = subjectAddress.trim().uppercase(),
            subjectName = subjectName.trim().ifBlank { subjectAddress },
            latitude = latitude,
            longitude = longitude,
            accuracyMeters = accuracyMeters,
            timestampMs = clock()
        )
        val updated = (listOf(entry) + _state.value.locationHistory).take(MAX_HISTORY_ENTRIES)
        persistHistory(updated)
        _state.value = _state.value.copy(locationHistory = updated)
        return true
    }

    @Synchronized
    fun deleteHistoryEntry(entryId: String) {
        val updated = _state.value.locationHistory.filterNot { it.id == entryId }
        persistHistory(updated)
        _state.value = _state.value.copy(locationHistory = updated)
    }

    @Synchronized
    fun deleteHistoryForSubject(subjectAddress: String) {
        val norm = subjectAddress.trim().uppercase()
        val updated = _state.value.locationHistory.filterNot { it.subjectAddress == norm }
        persistHistory(updated)
        _state.value = _state.value.copy(locationHistory = updated)
    }

    @Synchronized
    fun clearAllLocationHistory() {
        store.remove(KEY_HISTORY)
        _state.value = _state.value.copy(locationHistory = emptyList())
    }

    // --- Enhanced Offline Map Controls ---

    @Synchronized
    fun updateMapControls(transform: (ProOfflineMapControls) -> ProOfflineMapControls) {
        val next = transform(_state.value.mapControls)
        persistMapControls(next)
        _state.value = _state.value.copy(mapControls = next)
    }

    fun formatCoordinates(latitude: Double, longitude: Double): String {
        return when (_state.value.mapControls.coordinateFormat) {
            CoordinateFormat.DECIMAL_DEGREES ->
                String.format(Locale.US, "%.5f, %.5f", latitude, longitude)
            CoordinateFormat.DMS ->
                "${toDms(latitude, 'N', 'S')}  ${toDms(longitude, 'E', 'W')}"
        }
    }

    private fun toDms(value: Double, posHemisphere: Char, negHemisphere: Char): String {
        val hemi = if (value >= 0) posHemisphere else negHemisphere
        val abs = kotlin.math.abs(value)
        val deg = abs.toInt()
        val minFull = (abs - deg) * 60.0
        val min = minFull.toInt()
        val sec = (minFull - min) * 60.0
        return String.format(Locale.US, "%d°%02d'%04.1f\"%c", deg, min, sec, hemi)
    }

    // --- Persistence helpers (pure Kotlin line-delimited encoding for JVM testability) ---

    private fun loadInitialState(): ProFindState {
        return ProFindState(
            contactGroups = loadGroups(),
            savedLocations = loadLocations(),
            proximityRules = loadProximityRules(),
            locationHistory = loadHistory(),
            isHistoryConsentEnabled = store.getString(KEY_HISTORY_CONSENT)?.toBooleanStrictOrNull() ?: false,
            mapControls = loadMapControls()
        )
    }

    private fun persistGroups(groups: List<TrustedContactGroup>) {
        val encoded = groups.joinToString("\n") { g ->
            listOf(
                g.id,
                esc(g.name),
                g.memberAddresses.joinToString(";"),
                g.proximityRadiusMeters.toString(),
                g.createdAtMs.toString()
            ).joinToString("|")
        }
        store.putString(KEY_GROUPS, encoded)
    }

    private fun loadGroups(): List<TrustedContactGroup> {
        val raw = store.getString(KEY_GROUPS).orEmpty()
        if (raw.isBlank()) return emptyList()
        return raw.lines().mapNotNull { line ->
            val p = line.split("|")
            if (p.size < 5) return@mapNotNull null
            TrustedContactGroup(
                id = p[0],
                name = unesc(p[1]),
                memberAddresses = p[2].split(";").map { it.trim().uppercase() }.filter { it.isNotBlank() }.toSet(),
                proximityRadiusMeters = p[3].toFloatOrNull() ?: 150f,
                createdAtMs = p[4].toLongOrNull() ?: 0L
            )
        }
    }

    private fun persistLocations(locations: List<SavedLocation>) {
        val encoded = locations.joinToString("\n") { l ->
            listOf(
                l.id,
                esc(l.label),
                l.category.name,
                l.latitude.toString(),
                l.longitude.toString(),
                esc(l.note),
                l.savedAtMs.toString()
            ).joinToString("|")
        }
        store.putString(KEY_SAVED_LOCATIONS, encoded)
    }

    private fun loadLocations(): List<SavedLocation> {
        val raw = store.getString(KEY_SAVED_LOCATIONS).orEmpty()
        if (raw.isBlank()) return emptyList()
        return raw.lines().mapNotNull { line ->
            val p = line.split("|")
            if (p.size < 7) return@mapNotNull null
            val lat = p[3].toDoubleOrNull() ?: return@mapNotNull null
            val lon = p[4].toDoubleOrNull() ?: return@mapNotNull null
            SavedLocation(
                id = p[0],
                label = unesc(p[1]),
                category = SavedLocationCategory.entries.firstOrNull { it.name == p[2] } ?: SavedLocationCategory.CUSTOM,
                latitude = lat,
                longitude = lon,
                note = unesc(p[5]),
                savedAtMs = p[6].toLongOrNull() ?: 0L
            )
        }
    }

    private fun persistProximityRules(rules: List<ProximityAlertRule>) {
        val encoded = rules.joinToString("\n") { r ->
            listOf(
                r.id,
                esc(r.targetLabel),
                r.targetAddress ?: "",
                r.radiusMeters.toString(),
                r.triggerType.name,
                r.enabled.toString(),
                r.cooldownMs.toString(),
                r.lastTriggeredAtMs.toString()
            ).joinToString("|")
        }
        store.putString(KEY_PROXIMITY_RULES, encoded)
    }

    private fun loadProximityRules(): List<ProximityAlertRule> {
        val raw = store.getString(KEY_PROXIMITY_RULES).orEmpty()
        if (raw.isBlank()) return emptyList()
        return raw.lines().mapNotNull { line ->
            val p = line.split("|")
            if (p.size < 8) return@mapNotNull null
            ProximityAlertRule(
                id = p[0],
                targetLabel = unesc(p[1]),
                targetAddress = p[2].takeIf { it.isNotBlank() },
                radiusMeters = p[3].toFloatOrNull() ?: 100f,
                triggerType = ProximityTriggerType.entries.firstOrNull { it.name == p[4] } ?: ProximityTriggerType.ON_APPROACH,
                enabled = p[5].toBooleanStrictOrNull() ?: true,
                cooldownMs = p[6].toLongOrNull() ?: 30_000L,
                lastTriggeredAtMs = p[7].toLongOrNull() ?: 0L
            )
        }
    }

    private fun persistHistory(history: List<LocationHistoryEntry>) {
        val encoded = history.joinToString("\n") { h ->
            listOf(
                h.id,
                h.subjectAddress,
                esc(h.subjectName),
                h.latitude.toString(),
                h.longitude.toString(),
                h.accuracyMeters.toString(),
                h.timestampMs.toString()
            ).joinToString("|")
        }
        store.putString(KEY_HISTORY, encoded)
    }

    private fun loadHistory(): List<LocationHistoryEntry> {
        val raw = store.getString(KEY_HISTORY).orEmpty()
        if (raw.isBlank()) return emptyList()
        return raw.lines().mapNotNull { line ->
            val p = line.split("|")
            if (p.size < 7) return@mapNotNull null
            val lat = p[3].toDoubleOrNull() ?: return@mapNotNull null
            val lon = p[4].toDoubleOrNull() ?: return@mapNotNull null
            LocationHistoryEntry(
                id = p[0],
                subjectAddress = p[1],
                subjectName = unesc(p[2]),
                latitude = lat,
                longitude = lon,
                accuracyMeters = p[5].toFloatOrNull() ?: 0f,
                timestampMs = p[6].toLongOrNull() ?: 0L
            )
        }
    }

    private fun persistMapControls(controls: ProOfflineMapControls) {
        val encoded = listOf(
            controls.showSavedLocations,
            controls.showHistoryBreadcrumbs,
            controls.showProximityRadiusRing,
            controls.autoRotateToCompass,
            controls.coordinateFormat.name
        ).joinToString("|")
        store.putString(KEY_MAP_CONTROLS, encoded)
    }

    private fun loadMapControls(): ProOfflineMapControls {
        val raw = store.getString(KEY_MAP_CONTROLS).orEmpty()
        val p = raw.split("|")
        if (p.size < 5) return ProOfflineMapControls()
        return ProOfflineMapControls(
            showSavedLocations = p[0].toBooleanStrictOrNull() ?: true,
            showHistoryBreadcrumbs = p[1].toBooleanStrictOrNull() ?: true,
            showProximityRadiusRing = p[2].toBooleanStrictOrNull() ?: true,
            autoRotateToCompass = p[3].toBooleanStrictOrNull() ?: false,
            coordinateFormat = CoordinateFormat.entries.firstOrNull { it.name == p[4] } ?: CoordinateFormat.DECIMAL_DEGREES
        )
    }

    private fun esc(s: String): String = s.replace("\\", "\\\\").replace("|", "\\p").replace("\n", "\\n")
    private fun unesc(s: String): String = s.replace("\\n", "\n").replace("\\p", "|").replace("\\\\", "\\")

    companion object {
        private const val PREFS_NAME = "bluelink_pro_find_prefs"
        private const val KEY_GROUPS = "pro_contact_groups"
        private const val KEY_SAVED_LOCATIONS = "pro_saved_locations"
        private const val KEY_PROXIMITY_RULES = "pro_proximity_rules"
        private const val KEY_HISTORY = "pro_location_history"
        private const val KEY_HISTORY_CONSENT = "pro_location_history_consent"
        private const val KEY_MAP_CONTROLS = "pro_map_controls"
        private const val MAX_HISTORY_ENTRIES = 250
    }
}
