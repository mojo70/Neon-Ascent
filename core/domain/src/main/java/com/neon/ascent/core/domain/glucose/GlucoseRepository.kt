package com.neon.ascent.core.domain.glucose

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Single source of truth for glucose readings (primary Dexcom Share with optional Nightscout fallback).
 */
interface GlucoseRepository {
    /**
     * Epoch timestamp (UTC millis) of the most recent successful poll
     * ([GlucoseRefreshResult.NewData] or [GlucoseRefreshResult.NoNewData]), or `null` if none yet.
     */
    val lastSuccessfulPoll: StateFlow<Long?>

    /**
     * Upstream source that supplied the most recent successful poll result, or `null` before
     * any poll has succeeded.
     */
    val activeSource: StateFlow<GlucoseDataSource?>
        get() = DEFAULT_ACTIVE_SOURCE

    /**
     * Latest runtime outcome from an automatic Nightscout fallback attempt so the UI can surface
     * background 401/unreachable/timeout errors without polling secrets.
     */
    val fallbackStatus: StateFlow<NightscoutFallbackStatus>
        get() = DEFAULT_FALLBACK_STATUS

    /** Clears any recorded background Nightscout fallback status (e.g., when editing or clearing config). */
    fun clearFallbackStatus() {}

    /** Observes the most recent persisted glucose reading, or null if none exist. */
    fun observeLatest(): Flow<GlucoseReading?>

    /**
     * Polls Dexcom Share (and falls back to Nightscout when enabled and needed) for recent
     * readings and persists them locally.
     *
     * Returns [GlucoseRefreshResult] so callers can distinguish newly arrived readings
     * ([GlucoseRefreshResult.NewData]), a healthy poll with no new data
     * ([GlucoseRefreshResult.NoNewData]), and a failed request
     * ([GlucoseRefreshResult.RequestFailed]).
     */
    suspend fun refresh(): GlucoseRefreshResult

    /** Returns persisted readings from the last [hours] hours, newest first. */
    suspend fun getHistory(hours: Int): List<GlucoseReading>

    companion object {
        private val DEFAULT_ACTIVE_SOURCE: StateFlow<GlucoseDataSource?> = MutableStateFlow(null)
        private val DEFAULT_FALLBACK_STATUS: StateFlow<NightscoutFallbackStatus> =
            MutableStateFlow(NightscoutFallbackStatus.Idle)
    }
}
