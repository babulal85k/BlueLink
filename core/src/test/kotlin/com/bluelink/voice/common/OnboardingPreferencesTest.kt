package com.bluelink.voice.common

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingPreferencesTest {

    private class FakeStore : OnboardingKeyValueStore {
        private val map = mutableMapOf<String, Boolean>()
        override fun getBoolean(key: String, defaultValue: Boolean): Boolean = map[key] ?: defaultValue
        override fun putBoolean(key: String, value: Boolean) {
            map[key] = value
        }
    }

    @Test
    fun onboardingPreferences_defaultsFalsePersistsCompletionAndResets() {
        val store = FakeStore()
        val prefs = OnboardingPreferences(store)

        // First-time user has not completed onboarding
        assertFalse(prefs.hasCompletedOnboarding.value)

        // Completing updates flow and persists
        prefs.markCompleted()
        assertTrue(prefs.hasCompletedOnboarding.value)
        assertTrue(OnboardingPreferences(store).hasCompletedOnboarding.value)

        // Replay tutorial resets back to false
        prefs.reset()
        assertFalse(prefs.hasCompletedOnboarding.value)
        assertFalse(OnboardingPreferences(store).hasCompletedOnboarding.value)
    }
}
