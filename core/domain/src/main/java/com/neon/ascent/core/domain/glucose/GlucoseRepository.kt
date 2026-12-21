package com.neon.ascent.core.domain.glucose

import kotlinx.coroutines.flow.Flow

/**
 * Single source of truth for Dexcom Share glucose readings.
 */
interface GlucoseRepository {
    /** Observes the most recent persisted glucose reading, or null if none exist. */
    fun observeLatest(): Flow<GlucoseReading?>

    /** Polls Dexcom Share for recent readings and persists them locally. */
    suspend fun refresh(): Result<Unit>

    /** Returns persisted readings from the last [hours] hours, newest first. */
    suspend fun getHistory(hours: Int): List<GlucoseReading>
}
