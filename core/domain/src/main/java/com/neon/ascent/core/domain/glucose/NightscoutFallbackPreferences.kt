package com.neon.ascent.core.domain.glucose

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * Persistence contract for non-secret Nightscout fallback preferences.
 *
 * The Nightscout API secret / access token is stored separately in encrypted storage.
 */
interface NightscoutFallbackPreferences {
    /** Emits persisted Nightscout fallback settings (disabled by default). */
    val nightscoutSettings: Flow<NightscoutFallbackSettings>

    /** Persists updated Nightscout fallback settings. */
    suspend fun setNightscoutSettings(settings: NightscoutFallbackSettings)

    /**
     * Emits `true` when a backup/P2P restore imported a Nightscout URL whose API secret/token
     * was excluded per Standing Rule #6 and may need to be re-entered on this device.
     */
    val nightscoutTokenReentryPending: Flow<Boolean>
        get() = flowOf(false)

    /** Updates the post-restore Nightscout token re-entry hint flag. */
    suspend fun setNightscoutTokenReentryPending(pending: Boolean) {}
}
