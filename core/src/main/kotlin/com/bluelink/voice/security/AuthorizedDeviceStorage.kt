package com.bluelink.voice.security

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

data class AuthorizedDevice(
    val address: String,
    val name: String,
    val publicKeyBase64: String,
    val isVerified: Boolean,
    val verifiedTimestamp: Long,
    val findAutoShareEnabled: Boolean = true
)

/**
 * Persists authorized and cryptographically verified devices in local storage.
 */
class AuthorizedDeviceStorage(context: Context) {

    private val prefs: SharedPreferences = context.getSharedPreferences(
        "bluelink_authorized_devices",
        Context.MODE_PRIVATE
    )

    private val _authorizedDevices = MutableStateFlow<List<AuthorizedDevice>>(emptyList())
    val authorizedDevices: StateFlow<List<AuthorizedDevice>> = _authorizedDevices.asStateFlow()

    init {
        loadDevices()
    }

    @Synchronized
    fun isDeviceAuthorized(address: String): Boolean {
        val dev = getAuthorizedDevice(address)
        return dev != null && dev.isVerified
    }

    @Synchronized
    fun isFindAutoShareEnabled(address: String): Boolean {
        val dev = getAuthorizedDevice(address) ?: return false
        return dev.isVerified && dev.findAutoShareEnabled
    }

    @Synchronized
    fun getAuthorizedDevice(address: String): AuthorizedDevice? {
        val jsonStr = prefs.getString("dev_$address", null) ?: return null
        return try {
            val json = JSONObject(jsonStr)
            AuthorizedDevice(
                address = json.getString("address"),
                name = json.getString("name"),
                publicKeyBase64 = json.getString("publicKey"),
                isVerified = json.getBoolean("isVerified"),
                verifiedTimestamp = json.getLong("verifiedTimestamp"),
                findAutoShareEnabled = json.optBoolean("findAutoShareEnabled", true)
            )
        } catch (_: Exception) {
            null
        }
    }

    @Synchronized
    fun saveAuthorizedDevice(
        address: String,
        name: String,
        publicKeyBytes: ByteArray,
        isVerified: Boolean,
        findAutoShareEnabled: Boolean = true
    ) {
        val pubBase64 = Base64.encodeToString(publicKeyBytes, Base64.NO_WRAP)
        val json = JSONObject().apply {
            put("address", address)
            put("name", name)
            put("publicKey", pubBase64)
            put("isVerified", isVerified)
            put("verifiedTimestamp", System.currentTimeMillis())
            put("findAutoShareEnabled", findAutoShareEnabled)
        }
        prefs.edit().putString("dev_$address", json.toString()).apply()
        loadDevices()
    }

    @Synchronized
    fun setFindAutoShareEnabled(address: String, enabled: Boolean) {
        val existing = getAuthorizedDevice(address) ?: return
        val jsonStr = prefs.getString("dev_$address", null) ?: return
        try {
            val json = JSONObject(jsonStr).apply {
                put("findAutoShareEnabled", enabled)
                put("name", existing.name)
            }
            prefs.edit().putString("dev_$address", json.toString()).apply()
            loadDevices()
        } catch (_: Exception) {}
    }

    @Synchronized
    fun revokeDevice(address: String) {
        prefs.edit().remove("dev_$address").apply()
        loadDevices()
    }

    private fun loadDevices() {
        val list = mutableListOf<AuthorizedDevice>()
        for ((key, value) in prefs.all) {
            if (key.startsWith("dev_") && value is String) {
                try {
                    val json = JSONObject(value)
                    list.add(
                        AuthorizedDevice(
                            address = json.getString("address"),
                            name = json.getString("name"),
                            publicKeyBase64 = json.getString("publicKey"),
                            isVerified = json.getBoolean("isVerified"),
                            verifiedTimestamp = json.getLong("verifiedTimestamp"),
                            findAutoShareEnabled = json.optBoolean("findAutoShareEnabled", true)
                        )
                    )
                } catch (_: Exception) {
                }
            }
        }
        _authorizedDevices.value = list
    }
}
