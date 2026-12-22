package com.neon.ascent.core.data.glucose

import com.neon.ascent.core.domain.glucose.NightscoutFallbackPreferences
import com.neon.ascent.core.domain.glucose.NightscoutFallbackSettings
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Provides runtime Nightscout fallback preferences and credentials to [GlucoseRepositoryImpl]
 * and [NightscoutSource].
 */
interface NightscoutFallbackConfigProvider {
    /** Returns the current fallback enablement, base URL, and stale-reading threshold. */
    suspend fun getFallbackSettings(): NightscoutFallbackSettings

    /**
     * Returns a ready-to-use [NightscoutConfig] if Nightscout fallback is enabled and configured,
     * or `null` otherwise.
     */
    suspend fun getNightscoutConfigOrNull(): NightscoutConfig?
}

/**
 * Production [NightscoutFallbackConfigProvider] backed by [NightscoutFallbackPreferences]
 * (DataStore) and [NightscoutCredentialStore] (Android Keystore encrypted storage).
 */
@Singleton
class StoredNightscoutFallbackConfigProvider @Inject constructor(
    private val preferences: NightscoutFallbackPreferences,
    private val credentialStore: NightscoutCredentialStore,
) : NightscoutFallbackConfigProvider {

    override suspend fun getFallbackSettings(): NightscoutFallbackSettings =
        preferences.nightscoutSettings.first()

    override suspend fun getNightscoutConfigOrNull(): NightscoutConfig? {
        val settings = preferences.nightscoutSettings.first()
        if (!settings.isActive) return null
        return NightscoutConfig(
            baseUrl = settings.baseUrl.trim(),
            apiSecret = credentialStore.getApiSecret(),
        )
    }
}

/**
 * No-op provider keeping Nightscout fallback disabled (used in Share-only unit tests).
 */
class DisabledNightscoutFallbackConfigProvider : NightscoutFallbackConfigProvider {
    override suspend fun getFallbackSettings(): NightscoutFallbackSettings =
        NightscoutFallbackSettings(enabled = false)

    override suspend fun getNightscoutConfigOrNull(): NightscoutConfig? = null
}
