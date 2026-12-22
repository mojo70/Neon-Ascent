package com.neon.ascent.core.domain.glucose

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/**
 * Single source of truth for glucose readings (primary Dexcom Share with optional Nightscout fallback).
 *
 * Readings are strictly isolated per [GlucoseSubject] and are never mixed, averaged, or charted
 * across different people.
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

    /**
     * Observes all known [GlucoseSubject] entries (sorted with [GlucoseSubjectType.SELF] first,
     * followed by [GlucoseSubjectType.OTHER] subjects alphabetically).
     */
    fun observeSubjects(): Flow<List<GlucoseSubject>> = flowOf(listOf(GlucoseSubject.self()))

    /**
     * Observes the currently active follower [GlucoseSubject] (defaults to [GlucoseSubject.self]).
     */
    fun observeActiveSubject(): Flow<GlucoseSubject> = flowOf(GlucoseSubject.self())

    /** Updates the active follower [GlucoseSubject] and persists its subject metadata. */
    suspend fun setActiveSubject(subject: GlucoseSubject) {}

    /** Observes the most recent persisted glucose reading for the active subject, or null if none exist. */
    fun observeLatest(): Flow<GlucoseReading?>

    /**
     * Observes the most recent persisted glucose reading strictly for [subjectId],
     * or `null` if none exist.
     */
    fun observeLatestForSubject(subjectId: String): Flow<GlucoseReading?> =
        observeLatest().map { reading -> reading?.takeIf { it.subjectId == subjectId } }

    /**
     * Observes persisted readings for the active subject at or after [sinceTimestampMillis]
     * (UTC epoch millis), newest first, including both Dexcom Share and Nightscout-mapped readings.
     */
    fun observeHistory(sinceTimestampMillis: Long): Flow<List<GlucoseReading>> =
        observeLatest().map {
            val now = System.currentTimeMillis()
            val spanMillis = (now - sinceTimestampMillis).coerceAtLeast(0L)
            val hours = ((spanMillis + 3_599_999L) / 3_600_000L)
                .coerceIn(1L, Int.MAX_VALUE.toLong())
                .toInt()
            getHistory(hours).filter { it.timestamp >= sinceTimestampMillis }
        }

    /**
     * Observes persisted readings strictly filtered to [subjectId] at or after
     * [sinceTimestampMillis] (UTC epoch millis), newest first.
     */
    fun observeHistoryForSubject(
        subjectId: String,
        sinceTimestampMillis: Long,
    ): Flow<List<GlucoseReading>> =
        observeHistory(sinceTimestampMillis).map { readings ->
            readings.filter { it.subjectId == subjectId }
        }

    /**
     * Polls Dexcom Share (and falls back to Nightscout when enabled and needed) for recent
     * readings and persists them locally under the active [GlucoseSubject].
     *
     * Returns [GlucoseRefreshResult] so callers can distinguish newly arrived readings
     * ([GlucoseRefreshResult.NewData]), a healthy poll with no new data
     * ([GlucoseRefreshResult.NoNewData]), and a failed request
     * ([GlucoseRefreshResult.RequestFailed]).
     */
    suspend fun refresh(): GlucoseRefreshResult

    /** Returns persisted readings for the active subject from the last [hours] hours, newest first. */
    suspend fun getHistory(hours: Int): List<GlucoseReading>

    companion object {
        private val DEFAULT_ACTIVE_SOURCE: StateFlow<GlucoseDataSource?> = MutableStateFlow(null)
        private val DEFAULT_FALLBACK_STATUS: StateFlow<NightscoutFallbackStatus> =
            MutableStateFlow(NightscoutFallbackStatus.Idle)
    }
}
