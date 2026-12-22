package com.neon.ascent.core.domain.glucose

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * Single source of truth for Dexcom Share glucose readings.
 */
interface GlucoseRepository {
    /**
     * Epoch timestamp (UTC millis) of the most recent successful Dexcom Share poll
     * ([GlucoseRefreshResult.NewData] or [GlucoseRefreshResult.NoNewData]), or `null` if none yet.
     */
    val lastSuccessfulPoll: StateFlow<Long?>

    /** Observes the most recent persisted glucose reading, or null if none exist. */
    fun observeLatest(): Flow<GlucoseReading?>

    /**
     * Polls Dexcom Share for recent readings and persists them locally.
     *
     * Returns [GlucoseRefreshResult] so callers can distinguish newly arrived readings
     * ([GlucoseRefreshResult.NewData]), a healthy poll with no new data
     * ([GlucoseRefreshResult.NoNewData]), and a failed request
     * ([GlucoseRefreshResult.RequestFailed]).
     */
    suspend fun refresh(): GlucoseRefreshResult

    /** Returns persisted readings from the last [hours] hours, newest first. */
    suspend fun getHistory(hours: Int): List<GlucoseReading>
}
