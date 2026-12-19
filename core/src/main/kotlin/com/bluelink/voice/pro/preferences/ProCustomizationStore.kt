package com.bluelink.voice.pro.preferences

import android.content.Context
import com.bluelink.voice.security.AuthorizedDeviceKeyValueStore
import com.bluelink.voice.security.SharedPreferencesAuthorizedDeviceStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ProThemePreset(
    val displayName: String,
    val description: String,
    val isDarkPreferred: Boolean
) {
    AURORA_DEFAULT("Aurora Slate", "Signature BlueLink midnight & ocean theme", true),
    OBSIDIAN_GOLD("Obsidian Gold", "AMOLED pitch-black with warm amber-gold accents", true),
    EMERALD_TACTICAL("Emerald Tactical", "Low-glare night ops slate with tactical emerald", true),
    CRIMSON_STEALTH("Crimson Stealth", "High-contrast dark charcoal with crimson alerts", true),
    ARCTIC_FROST("Arctic Frost", "Crisp high-visibility daylight porcelain & cobalt", false)
}

enum class NotificationProfile(
    val displayName: String,
    val description: String,
    val vibrateOnly: Boolean,
    val allowUnverifiedCallAlerts: Boolean
) {
    STANDARD("Standard", "Ring, vibration, and banners for calls & messages", false, true),
    STEALTH_VIBRATE("Stealth Vibrate", "Silent haptic-only notifications with no ringtone", true, true),
    OUTDOOR_PRIORITY("Outdoor High-Priority", "Maximum prominence alerts for field & trail use", false, true),
    QUIET_VERIFIED_ONLY("Quiet (Verified Only)", "Silences unverified peers; allows verified contacts", false, false)
}

enum class ProAudioBitrate(val bitrateBps: Int, val label: String) {
    LOW_16K(16_000, "16 kbps (Extended Range)"),
    BALANCED_20K(20_000, "20 kbps (Balanced)"),
    HD_PRO_32K(32_000, "32 kbps (Pro HD Voice)")
}

data class ProCustomizationState(
    val themePreset: ProThemePreset = ProThemePreset.AURORA_DEFAULT,
    val notificationProfile: NotificationProfile = NotificationProfile.STANDARD,
    val audioBitrate: ProAudioBitrate = ProAudioBitrate.BALANCED_20K,
    val autoSpeakerphoneOnCall: Boolean = false,
    val lowLatencyJitterBuffer: Boolean = true,
    val pinnedShortcutAddresses: Set<String> = emptySet()
)

class ProCustomizationStore(
    private val store: AuthorizedDeviceKeyValueStore
) {
    constructor(context: Context) : this(
        store = SharedPreferencesAuthorizedDeviceStore(
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        )
    )

    private val _state = MutableStateFlow(loadState())
    val state: StateFlow<ProCustomizationState> = _state.asStateFlow()

    @Synchronized
    fun setThemePreset(preset: ProThemePreset) {
        store.putString(KEY_THEME, preset.name)
        _state.value = _state.value.copy(themePreset = preset)
    }

    @Synchronized
    fun setNotificationProfile(profile: NotificationProfile) {
        store.putString(KEY_NOTIFICATION_PROFILE, profile.name)
        _state.value = _state.value.copy(notificationProfile = profile)
    }

    @Synchronized
    fun setAudioBitrate(bitrate: ProAudioBitrate) {
        store.putString(KEY_AUDIO_BITRATE, bitrate.name)
        _state.value = _state.value.copy(audioBitrate = bitrate)
    }

    @Synchronized
    fun setAutoSpeakerphoneOnCall(enabled: Boolean) {
        store.putString(KEY_AUTO_SPEAKER, enabled.toString())
        _state.value = _state.value.copy(autoSpeakerphoneOnCall = enabled)
    }

    @Synchronized
    fun setLowLatencyJitterBuffer(enabled: Boolean) {
        store.putString(KEY_LOW_LATENCY, enabled.toString())
        _state.value = _state.value.copy(lowLatencyJitterBuffer = enabled)
    }

    @Synchronized
    fun setPinnedShortcut(address: String, pinned: Boolean) {
        val norm = address.trim().uppercase()
        if (norm.isBlank()) return
        val next = if (pinned) {
            _state.value.pinnedShortcutAddresses + norm
        } else {
            _state.value.pinnedShortcutAddresses - norm
        }
        store.putString(KEY_PINNED_SHORTCUTS, next.joinToString(";"))
        _state.value = _state.value.copy(pinnedShortcutAddresses = next)
    }

    private fun loadState(): ProCustomizationState {
        val theme = store.getString(KEY_THEME)?.let { name ->
            ProThemePreset.entries.firstOrNull { it.name == name }
        } ?: ProThemePreset.AURORA_DEFAULT
        val profile = store.getString(KEY_NOTIFICATION_PROFILE)?.let { name ->
            NotificationProfile.entries.firstOrNull { it.name == name }
        } ?: NotificationProfile.STANDARD
        val bitrate = store.getString(KEY_AUDIO_BITRATE)?.let { name ->
            ProAudioBitrate.entries.firstOrNull { it.name == name }
        } ?: ProAudioBitrate.BALANCED_20K
        val autoSpeaker = store.getString(KEY_AUTO_SPEAKER)?.toBooleanStrictOrNull() ?: false
        val lowLatency = store.getString(KEY_LOW_LATENCY)?.toBooleanStrictOrNull() ?: true
        val pinned = store.getString(KEY_PINNED_SHORTCUTS)
            .orEmpty()
            .split(";")
            .map { it.trim().uppercase() }
            .filter { it.isNotBlank() }
            .toSet()

        return ProCustomizationState(
            themePreset = theme,
            notificationProfile = profile,
            audioBitrate = bitrate,
            autoSpeakerphoneOnCall = autoSpeaker,
            lowLatencyJitterBuffer = lowLatency,
            pinnedShortcutAddresses = pinned
        )
    }

    companion object {
        private const val PREFS_NAME = "bluelink_pro_customization"
        private const val KEY_THEME = "theme_preset"
        private const val KEY_NOTIFICATION_PROFILE = "notification_profile"
        private const val KEY_AUDIO_BITRATE = "audio_bitrate"
        private const val KEY_AUTO_SPEAKER = "auto_speakerphone"
        private const val KEY_LOW_LATENCY = "low_latency_jitter"
        private const val KEY_PINNED_SHORTCUTS = "pinned_shortcuts"
    }
}
