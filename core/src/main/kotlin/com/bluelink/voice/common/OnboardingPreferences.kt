package com.bluelink.voice.common

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

interface OnboardingKeyValueStore {
    fun getBoolean(key: String, defaultValue: Boolean): Boolean
    fun putBoolean(key: String, value: Boolean)
}

private class SharedPrefsOnboardingStore(
    private val prefs: SharedPreferences
) : OnboardingKeyValueStore {
    override fun getBoolean(key: String, defaultValue: Boolean): Boolean =
        prefs.getBoolean(key, defaultValue)

    override fun putBoolean(key: String, value: Boolean) {
        prefs.edit().putBoolean(key, value).apply()
    }
}

/**
 * Persists whether the user has completed the first-time BlueLink walkthrough tutorial.
 */
class OnboardingPreferences(
    private val store: OnboardingKeyValueStore
) {
    constructor(context: Context) : this(
        SharedPrefsOnboardingStore(
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        )
    )

    private val _hasCompletedOnboarding = MutableStateFlow(
        store.getBoolean(KEY_COMPLETED, false)
    )
    val hasCompletedOnboarding: StateFlow<Boolean> = _hasCompletedOnboarding.asStateFlow()

    @Synchronized
    fun markCompleted() {
        store.putBoolean(KEY_COMPLETED, true)
        _hasCompletedOnboarding.value = true
    }

    @Synchronized
    fun reset() {
        store.putBoolean(KEY_COMPLETED, false)
        _hasCompletedOnboarding.value = false
    }

    companion object {
        private const val PREFS_NAME = "bluelink_onboarding_prefs"
        private const val KEY_COMPLETED = "onboarding_completed_v1"
    }
}
