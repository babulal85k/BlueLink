package com.bluelink.voice.pro.maps

import android.content.Context
import android.content.SharedPreferences
import okhttp3.Cache
import okhttp3.OkHttpClient
import org.maplibre.android.module.http.HttpRequestUtil
import java.io.File
import java.net.URI
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

enum class MapProviderTileFormat {
    RASTER_XYZ,
    VECTOR_STYLE_JSON,
    SATELLITE_HYBRID_RASTER
}

sealed class MapProviderAuth {
    data object None : MapProviderAuth()
    data class QueryParam(val paramName: String, val apiKey: String) : MapProviderAuth()
    data class HeaderAuth(val headerName: String, val headerValue: String) : MapProviderAuth()
}

/**
 * Configurable online map provider abstraction exclusive to BlueLink Pro (`:pro`).
 * Never hardcoded throughout the UI — supports online raster street tiles, online vector styles,
 * genuine satellite+labels hybrid providers, provider-specific attribution, and provider auth.
 */
data class OnlineMapProviderConfig(
    val id: String,
    val displayName: String,
    val format: MapProviderTileFormat,
    val tileUrlTemplate: String? = null,
    val labelOverlayUrlTemplate: String? = null,
    val styleJsonUrl: String? = null,
    val attributionText: String,
    val termsSummary: String,
    val minZoom: Int = 0,
    val maxZoom: Int = 19,
    val tileSize: Int = 256,
    val auth: MapProviderAuth = MapProviderAuth.None,
    val allowsOfflinePrefetch: Boolean = false,
    val supportsSatelliteHybrid: Boolean = false,
    val isCommunityTestingServer: Boolean = false
) {
    fun resolvedTileUrl(): String? = tileUrlTemplate?.let { appendQueryAuthIfNeeded(it) }
    fun resolvedLabelOverlayUrl(): String? = labelOverlayUrlTemplate?.let { appendQueryAuthIfNeeded(it) }
    fun resolvedStyleJsonUrl(): String? = styleJsonUrl?.let { appendQueryAuthIfNeeded(it) }

    fun primaryHost(): String? {
        val raw = when (format) {
            MapProviderTileFormat.VECTOR_STYLE_JSON -> styleJsonUrl
            MapProviderTileFormat.RASTER_XYZ,
            MapProviderTileFormat.SATELLITE_HYBRID_RASTER -> tileUrlTemplate
        } ?: return null
        return runCatching { URI(raw.replace("{z}", "0").replace("{x}", "0").replace("{y}", "0")).host }.getOrNull()
    }

    fun isValidForFormat(): Boolean {
        if (attributionText.isBlank()) return false
        return when (format) {
            MapProviderTileFormat.RASTER_XYZ -> {
                val url = tileUrlTemplate?.trim().orEmpty()
                url.startsWith("https://") && url.contains("{z}") && url.contains("{x}") && url.contains("{y}")
            }
            MapProviderTileFormat.VECTOR_STYLE_JSON -> {
                val url = styleJsonUrl?.trim().orEmpty()
                url.startsWith("https://")
            }
            MapProviderTileFormat.SATELLITE_HYBRID_RASTER -> {
                val sat = tileUrlTemplate?.trim().orEmpty()
                val validSat = sat.startsWith("https://") &&
                    sat.contains("{z}") && sat.contains("{x}") && sat.contains("{y}") &&
                    !sat.contains(OnlineMapProviderRegistry.OSM_TILE_HOST, ignoreCase = true)
                val labelsOk = labelOverlayUrlTemplate.isNullOrBlank() || (
                    labelOverlayUrlTemplate.trim().startsWith("https://") &&
                        labelOverlayUrlTemplate.contains("{z}") &&
                        labelOverlayUrlTemplate.contains("{x}") &&
                        labelOverlayUrlTemplate.contains("{y}")
                    )
                supportsSatelliteHybrid && validSat && labelsOk
            }
        }
    }

    private fun appendQueryAuthIfNeeded(url: String): String {
        val qAuth = auth as? MapProviderAuth.QueryParam ?: return url
        if (qAuth.paramName.isBlank() || qAuth.apiKey.isBlank()) return url
        val separator = if (url.contains("?")) "&" else "?"
        val encodedName = URLEncoder.encode(qAuth.paramName.trim(), "UTF-8")
        val encodedKey = URLEncoder.encode(qAuth.apiKey.trim(), "UTF-8")
        return "$url$separator$encodedName=$encodedKey"
    }
}

object OnlineMapProviderRegistry {
    const val OSM_STANDARD_ID = "osm-standard-testing"
    const val CUSTOM_STREET_ID = "custom-hosted-street"
    const val CUSTOM_HYBRID_ID = "custom-satellite-hybrid"

    const val OSM_TILE_HOST = "tile.openstreetmap.org"
    const val OSM_TILE_URL = "https://tile.openstreetmap.org/{z}/{x}/{y}.png"
    const val OSM_ATTRIBUTION = "© OpenStreetMap contributors"

    /**
     * Initial testing provider using OpenStreetMap's documented HTTPS standard tile server.
     * Strictly honors the OpenStreetMap Tile Usage Policy:
     * - Identifying User-Agent sent on every request
     * - Visible "© OpenStreetMap contributors" attribution
     * - Standard HTTP cache headers honored (never bypassed)
     * - Bulk downloading and offline prefetching strictly disabled
     * - Clearly disclosed as a community testing server, not a guaranteed commercial service
     */
    val OPEN_STREET_MAP_TESTING = OnlineMapProviderConfig(
        id = OSM_STANDARD_ID,
        displayName = "OpenStreetMap Standard (Testing)",
        format = MapProviderTileFormat.RASTER_XYZ,
        tileUrlTemplate = OSM_TILE_URL,
        attributionText = OSM_ATTRIBUTION,
        termsSummary = "OpenStreetMap community tile server for initial testing under the OSM Tile Usage Policy. " +
            "Not a guaranteed commercial service. HTTP cache headers are honored; bulk downloading and offline prefetching are disabled. " +
            "For production scale, switch to a hosted commercial provider or self-hosted tile server.",
        minZoom = 0,
        maxZoom = 19,
        tileSize = 256,
        auth = MapProviderAuth.None,
        allowsOfflinePrefetch = false,
        supportsSatelliteHybrid = false,
        isCommunityTestingServer = true
    )

    fun createHostedStreetProvider(
        displayName: String,
        format: MapProviderTileFormat,
        endpointUrl: String,
        attributionText: String,
        auth: MapProviderAuth = MapProviderAuth.None,
        maxZoom: Int = 20
    ): Result<OnlineMapProviderConfig> {
        require(format == MapProviderTileFormat.RASTER_XYZ || format == MapProviderTileFormat.VECTOR_STYLE_JSON) {
            "Street provider must be raster XYZ or vector style JSON."
        }
        val trimmedUrl = endpointUrl.trim()
        val trimmedAttr = attributionText.trim()
        val isOsmCommunity = trimmedUrl.contains(OSM_TILE_HOST, ignoreCase = true)
        val candidate = OnlineMapProviderConfig(
            id = CUSTOM_STREET_ID,
            displayName = displayName.trim().ifBlank { "Hosted Street Provider" },
            format = format,
            tileUrlTemplate = if (format == MapProviderTileFormat.RASTER_XYZ) trimmedUrl else null,
            styleJsonUrl = if (format == MapProviderTileFormat.VECTOR_STYLE_JSON) trimmedUrl else null,
            attributionText = trimmedAttr.ifBlank { OSM_ATTRIBUTION },
            termsSummary = if (isOsmCommunity) {
                OPEN_STREET_MAP_TESTING.termsSummary
            } else {
                "Configured hosted or self-hosted tile provider. Ensure your provider terms permit mobile map usage."
            },
            minZoom = 0,
            maxZoom = maxZoom.coerceIn(12, 22),
            tileSize = 256,
            auth = auth,
            allowsOfflinePrefetch = false,
            supportsSatelliteHybrid = false,
            isCommunityTestingServer = isOsmCommunity
        )
        return if (candidate.isValidForFormat()) {
            Result.success(candidate)
        } else {
            Result.failure(
                IllegalArgumentException(
                    if (format == MapProviderTileFormat.RASTER_XYZ) {
                        "Raster tile URL must use HTTPS and include {z}, {x}, and {y} placeholders."
                    } else {
                        "Vector style JSON URL must use HTTPS."
                    }
                )
            )
        }
    }

    /**
     * Creates a genuine Satellite + Street Labels Hybrid provider.
     * Rejects standard OpenStreetMap street tile URLs so Hybrid mode NEVER fakes satellite imagery.
     */
    fun createGenuineHybridProvider(
        displayName: String,
        satelliteTileUrl: String,
        streetLabelsOverlayUrl: String?,
        attributionText: String,
        auth: MapProviderAuth = MapProviderAuth.None,
        maxZoom: Int = 19
    ): Result<OnlineMapProviderConfig> {
        val satTrimmed = satelliteTileUrl.trim()
        if (satTrimmed.contains(OSM_TILE_HOST, ignoreCase = true)) {
            return Result.failure(
                IllegalArgumentException(
                    "OpenStreetMap standard street tiles cannot be used as satellite imagery. Configure a genuine satellite imagery provider."
                )
            )
        }
        val labelsTrimmed = streetLabelsOverlayUrl?.trim()?.takeIf { it.isNotBlank() }
        val candidate = OnlineMapProviderConfig(
            id = CUSTOM_HYBRID_ID,
            displayName = displayName.trim().ifBlank { "Satellite Hybrid Provider" },
            format = MapProviderTileFormat.SATELLITE_HYBRID_RASTER,
            tileUrlTemplate = satTrimmed,
            labelOverlayUrlTemplate = labelsTrimmed,
            attributionText = attributionText.trim(),
            termsSummary = "Configured satellite imagery and street labels provider. Ensure your provider license permits mobile Hybrid viewing.",
            minZoom = 0,
            maxZoom = maxZoom.coerceIn(12, 22),
            tileSize = 256,
            auth = auth,
            allowsOfflinePrefetch = false,
            supportsSatelliteHybrid = true,
            isCommunityTestingServer = false
        )
        return if (candidate.isValidForFormat()) {
            Result.success(candidate)
        } else {
            Result.failure(
                IllegalArgumentException(
                    "Provide an HTTPS satellite XYZ tile URL with {z}/{x}/{y} placeholders and visible provider attribution."
                )
            )
        }
    }
}

/**
 * Policy-compliant OkHttp configuration for MapLibre in BlueLink Pro.
 * - Sets an explicit identifying User-Agent header on every map request.
 * - Honors server HTTP cache headers via a standard OkHttp disk Cache (never bypasses caching).
 * - Never performs bulk downloads or offline tile prefetching.
 * - Scopes optional provider auth headers strictly to the configured provider host.
 */
object CompliantMapHttpClient {
    const val DEFAULT_USER_AGENT = "BlueLinkPro/1.0.0-pro (Android; com.bluelink.voice.pro)"
    private const val CACHE_DIR_NAME = "bluelink_pro_map_http_cache"
    private const val CACHE_SIZE_BYTES = 48L * 1024L * 1024L // 48 MB standard HTTP cache

    @Volatile
    private var configuredSignature: String? = null

    fun buildUserAgent(
        versionName: String = "1.0.0-pro",
        packageName: String = "com.bluelink.voice.pro"
    ): String = "BlueLinkPro/$versionName (Android; $packageName)"

    fun isOfflinePrefetchAllowed(provider: OnlineMapProviderConfig): Boolean {
        if (provider.isCommunityTestingServer) return false
        val host = provider.primaryHost().orEmpty()
        if (host.contains(OnlineMapProviderRegistry.OSM_TILE_HOST, ignoreCase = true)) return false
        return provider.allowsOfflinePrefetch
    }

    fun configureForMapLibre(
        context: Context,
        provider: OnlineMapProviderConfig
    ) {
        val headerAuth = provider.auth as? MapProviderAuth.HeaderAuth
        val providerHost = provider.primaryHost()
        val sig = "${provider.id}|$providerHost|${headerAuth?.headerName}|${headerAuth?.headerValue?.hashCode()}"
        if (configuredSignature == sig) return

        val appContext = context.applicationContext
        val versionName = runCatching {
            appContext.packageManager.getPackageInfo(appContext.packageName, 0).versionName
        }.getOrNull().orEmpty().ifBlank { "1.0.0-pro" }
        val userAgent = buildUserAgent(versionName = versionName, packageName = appContext.packageName)

        val cacheDir = File(appContext.cacheDir, CACHE_DIR_NAME)
        val client = OkHttpClient.Builder()
            .cache(Cache(cacheDir, CACHE_SIZE_BYTES))
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val original = chain.request()
                val reqBuilder = original.newBuilder()
                    .header("User-Agent", userAgent)
                // Scope provider auth headers strictly to the configured provider's own host
                if (headerAuth != null &&
                    headerAuth.headerName.isNotBlank() &&
                    headerAuth.headerValue.isNotBlank() &&
                    providerHost != null &&
                    original.url.host.equals(providerHost, ignoreCase = true)
                ) {
                    reqBuilder.header(headerAuth.headerName, headerAuth.headerValue)
                }
                // Intentionally do NOT add Cache-Control: no-cache or bypass server HTTP cache headers.
                chain.proceed(reqBuilder.build())
            }
            .build()

        runCatching { HttpRequestUtil.setOkHttpClient(client) }
        configuredSignature = sig
    }
}

/**
 * Local storage for the user's selected online street provider and optional genuine Hybrid satellite provider.
 * Exclusive to `:pro`.
 */
class ProMapProviderStore(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadStreetProvider(): OnlineMapProviderConfig {
        val useCustom = prefs.getBoolean(KEY_USE_CUSTOM_STREET, false)
        if (!useCustom) return OnlineMapProviderRegistry.OPEN_STREET_MAP_TESTING

        val formatName = prefs.getString(KEY_STREET_FORMAT, MapProviderTileFormat.RASTER_XYZ.name)
        val format = runCatching { MapProviderTileFormat.valueOf(formatName!!) }
            .getOrDefault(MapProviderTileFormat.RASTER_XYZ)
        val url = prefs.getString(KEY_STREET_URL, "").orEmpty()
        val name = prefs.getString(KEY_STREET_NAME, "Hosted Street Provider").orEmpty()
        val attribution = prefs.getString(KEY_STREET_ATTRIBUTION, OnlineMapProviderRegistry.OSM_ATTRIBUTION).orEmpty()
        val auth = loadAuth(PREFIX_STREET_AUTH)

        return OnlineMapProviderRegistry.createHostedStreetProvider(
            displayName = name,
            format = format,
            endpointUrl = url,
            attributionText = attribution,
            auth = auth
        ).getOrElse { OnlineMapProviderRegistry.OPEN_STREET_MAP_TESTING }
    }

    fun selectOpenStreetMapTesting() {
        prefs.edit().putBoolean(KEY_USE_CUSTOM_STREET, false).apply()
    }

    fun saveCustomStreetProvider(provider: OnlineMapProviderConfig) {
        val endpoint = when (provider.format) {
            MapProviderTileFormat.VECTOR_STYLE_JSON -> provider.styleJsonUrl.orEmpty()
            else -> provider.tileUrlTemplate.orEmpty()
        }
        prefs.edit()
            .putBoolean(KEY_USE_CUSTOM_STREET, true)
            .putString(KEY_STREET_NAME, provider.displayName)
            .putString(KEY_STREET_FORMAT, provider.format.name)
            .putString(KEY_STREET_URL, endpoint)
            .putString(KEY_STREET_ATTRIBUTION, provider.attributionText)
            .apply()
        saveAuth(PREFIX_STREET_AUTH, provider.auth)
    }

    fun loadHybridProvider(): OnlineMapProviderConfig? {
        val satUrl = prefs.getString(KEY_HYBRID_SAT_URL, null)?.trim()
        if (satUrl.isNullOrEmpty()) return null
        val labelsUrl = prefs.getString(KEY_HYBRID_LABELS_URL, null)
        val name = prefs.getString(KEY_HYBRID_NAME, "Satellite Hybrid").orEmpty()
        val attribution = prefs.getString(KEY_HYBRID_ATTRIBUTION, "").orEmpty()
        val auth = loadAuth(PREFIX_HYBRID_AUTH)
        return OnlineMapProviderRegistry.createGenuineHybridProvider(
            displayName = name,
            satelliteTileUrl = satUrl,
            streetLabelsOverlayUrl = labelsUrl,
            attributionText = attribution,
            auth = auth
        ).getOrNull()
    }

    fun saveHybridProvider(provider: OnlineMapProviderConfig) {
        prefs.edit()
            .putString(KEY_HYBRID_NAME, provider.displayName)
            .putString(KEY_HYBRID_SAT_URL, provider.tileUrlTemplate.orEmpty())
            .putString(KEY_HYBRID_LABELS_URL, provider.labelOverlayUrlTemplate.orEmpty())
            .putString(KEY_HYBRID_ATTRIBUTION, provider.attributionText)
            .apply()
        saveAuth(PREFIX_HYBRID_AUTH, provider.auth)
    }

    fun clearHybridProvider() {
        prefs.edit()
            .remove(KEY_HYBRID_NAME)
            .remove(KEY_HYBRID_SAT_URL)
            .remove(KEY_HYBRID_LABELS_URL)
            .remove(KEY_HYBRID_ATTRIBUTION)
            .apply()
    }

    private fun saveAuth(prefix: String, auth: MapProviderAuth) {
        val editor = prefs.edit()
        when (auth) {
            MapProviderAuth.None -> {
                editor.putString("${prefix}_type", "NONE")
                    .remove("${prefix}_k")
                    .remove("${prefix}_v")
            }
            is MapProviderAuth.QueryParam -> {
                editor.putString("${prefix}_type", "QUERY")
                    .putString("${prefix}_k", auth.paramName)
                    .putString("${prefix}_v", auth.apiKey)
            }
            is MapProviderAuth.HeaderAuth -> {
                editor.putString("${prefix}_type", "HEADER")
                    .putString("${prefix}_k", auth.headerName)
                    .putString("${prefix}_v", auth.headerValue)
            }
        }
        editor.apply()
    }

    private fun loadAuth(prefix: String): MapProviderAuth {
        return when (prefs.getString("${prefix}_type", "NONE")) {
            "QUERY" -> {
                val k = prefs.getString("${prefix}_k", "").orEmpty()
                val v = prefs.getString("${prefix}_v", "").orEmpty()
                if (k.isNotBlank() && v.isNotBlank()) MapProviderAuth.QueryParam(k, v) else MapProviderAuth.None
            }
            "HEADER" -> {
                val k = prefs.getString("${prefix}_k", "").orEmpty()
                val v = prefs.getString("${prefix}_v", "").orEmpty()
                if (k.isNotBlank() && v.isNotBlank()) MapProviderAuth.HeaderAuth(k, v) else MapProviderAuth.None
            }
            else -> MapProviderAuth.None
        }
    }

    companion object {
        private const val PREFS_NAME = "bluelink_pro_map_providers"
        private const val KEY_USE_CUSTOM_STREET = "use_custom_street"
        private const val KEY_STREET_NAME = "street_name"
        private const val KEY_STREET_FORMAT = "street_format"
        private const val KEY_STREET_URL = "street_url"
        private const val KEY_STREET_ATTRIBUTION = "street_attribution"
        private const val PREFIX_STREET_AUTH = "street_auth"

        private const val KEY_HYBRID_NAME = "hybrid_name"
        private const val KEY_HYBRID_SAT_URL = "hybrid_sat_url"
        private const val KEY_HYBRID_LABELS_URL = "hybrid_labels_url"
        private const val KEY_HYBRID_ATTRIBUTION = "hybrid_attribution"
        private const val PREFIX_HYBRID_AUTH = "hybrid_auth"
    }
}
