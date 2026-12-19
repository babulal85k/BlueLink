package com.bluelink.voice.bluetooth

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AutoConnectSettings(
    val isAutoConnectEnabled: Boolean = false,
    val isAutoReconnectEnabled: Boolean = true,
    val enabledAddresses: Set<String> = emptySet(),
    val excludedAddresses: Set<String> = emptySet(),
    val lastConnectedAddress: String? = null
) {
    fun isDeviceEnabled(address: String): Boolean {
        return if (isAutoConnectEnabled) {
            address !in excludedAddresses
        } else {
            address in enabledAddresses
        }
    }

    fun hasAnyEnabledDevice(pairedAddresses: Collection<String>): Boolean {
        return pairedAddresses.any { isDeviceEnabled(it) }
    }
}

interface AutoConnectKeyValueStore {
    fun getBoolean(key: String, defaultValue: Boolean): Boolean
    fun putBoolean(key: String, value: Boolean)
    fun getString(key: String, defaultValue: String?): String?
    fun putString(key: String, value: String?)
    fun getStringSet(key: String): Set<String>
    fun putStringSet(key: String, value: Set<String>)
}

private class SharedPrefsAutoConnectStore(
    private val prefs: SharedPreferences
) : AutoConnectKeyValueStore {
    override fun getBoolean(key: String, defaultValue: Boolean): Boolean =
        prefs.getBoolean(key, defaultValue)

    override fun putBoolean(key: String, value: Boolean) {
        prefs.edit().putBoolean(key, value).apply()
    }

    override fun getString(key: String, defaultValue: String?): String? =
        prefs.getString(key, defaultValue)

    override fun putString(key: String, value: String?) {
        prefs.edit().apply {
            if (value == null) remove(key) else putString(key, value)
        }.apply()
    }

    override fun getStringSet(key: String): Set<String> =
        prefs.getStringSet(key, emptySet())?.toSet() ?: emptySet()

    override fun putStringSet(key: String, value: Set<String>) {
        prefs.edit().putStringSet(key, value.toSet()).apply()
    }
}

/**
 * Persists paired-device auto-connect and dropped-link auto-reconnect preferences.
 */
class AutoConnectPreferences(
    private val store: AutoConnectKeyValueStore
) {
    constructor(context: Context) : this(
        SharedPrefsAutoConnectStore(
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        )
    )

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<AutoConnectSettings> = _settings.asStateFlow()

    @Synchronized
    fun setAutoConnectEnabled(enabled: Boolean) {
        store.putBoolean(KEY_AUTO_CONNECT_ENABLED, enabled)
        if (!enabled) {
            // Turning off the master switch disables per-device auto-connect too so OFF stops all attempts.
            store.putStringSet(KEY_ENABLED_ADDRESSES, emptySet())
        }
        _settings.value = loadSettings()
    }

    @Synchronized
    fun setDeviceAutoConnectEnabled(address: String, enabled: Boolean) {
        val current = _settings.value
        if (current.isAutoConnectEnabled) {
            val updatedExcluded = if (enabled) {
                current.excludedAddresses - address
            } else {
                current.excludedAddresses + address
            }
            store.putStringSet(KEY_EXCLUDED_ADDRESSES, updatedExcluded)
        } else {
            val updatedEnabled = if (enabled) {
                current.enabledAddresses + address
            } else {
                current.enabledAddresses - address
            }
            store.putStringSet(KEY_ENABLED_ADDRESSES, updatedEnabled)
        }
        _settings.value = loadSettings()
    }

    @Synchronized
    fun setAutoReconnectEnabled(enabled: Boolean) {
        store.putBoolean(KEY_AUTO_RECONNECT_ENABLED, enabled)
        _settings.value = loadSettings()
    }

    @Synchronized
    fun setLastConnectedAddress(address: String?) {
        store.putString(KEY_LAST_CONNECTED_ADDRESS, address)
        _settings.value = loadSettings()
    }

    private fun loadSettings(): AutoConnectSettings {
        return AutoConnectSettings(
            isAutoConnectEnabled = store.getBoolean(KEY_AUTO_CONNECT_ENABLED, false),
            isAutoReconnectEnabled = store.getBoolean(KEY_AUTO_RECONNECT_ENABLED, true),
            enabledAddresses = store.getStringSet(KEY_ENABLED_ADDRESSES),
            excludedAddresses = store.getStringSet(KEY_EXCLUDED_ADDRESSES),
            lastConnectedAddress = store.getString(KEY_LAST_CONNECTED_ADDRESS, null)
        )
    }

    companion object {
        private const val PREFS_NAME = "bluelink_auto_connect_prefs"
        private const val KEY_AUTO_CONNECT_ENABLED = "auto_connect_enabled"
        private const val KEY_AUTO_RECONNECT_ENABLED = "auto_reconnect_enabled"
        private const val KEY_ENABLED_ADDRESSES = "enabled_addresses"
        private const val KEY_EXCLUDED_ADDRESSES = "excluded_addresses"
        private const val KEY_LAST_CONNECTED_ADDRESS = "last_connected_address"
    }
}
