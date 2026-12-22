package com.neon.ascent.core.data.glucose

import android.util.Log
import com.neon.ascent.core.domain.glucose.GlucoseDataSource
import com.neon.ascent.core.domain.glucose.GlucoseReading
import com.neon.ascent.core.domain.glucose.GlucoseRefreshFailureReason
import com.neon.ascent.core.domain.glucose.GlucoseRefreshResult
import com.neon.ascent.core.domain.glucose.GlucoseRepository
import com.neon.ascent.core.domain.glucose.GlucoseSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Room-backed [GlucoseRepository] implementation synchronized from primary [ShareSource]
 * with optional [NightscoutSource] fallback.
 *
 * Strategy:
 * 1. Always prefer Dexcom Share.
 * 2. When Nightscout fallback is enabled and configured, query Nightscout only if Share fails
 *    or Share's newest reading is missing / older than the configured stale threshold.
 * 3. Persist and emit the best available reading (Share wins ties) with a [GlucoseDataSource]
 *    provenance flag.
 *
 * Room remains the single source of truth for all observations and history queries.
 * Concurrent [refresh] calls are serialized to avoid duplicate re-authentication storms.
 */
@Singleton
class GlucoseRepositoryImpl internal constructor(
    private val primarySource: GlucoseSource,
    private val glucoseDao: GlucoseDao,
    private val fallbackSource: GlucoseSource? = null,
    private val fallbackConfigProvider: NightscoutFallbackConfigProvider = DisabledNightscoutFallbackConfigProvider(),
    private val nowMillis: () -> Long = System::currentTimeMillis
) : GlucoseRepository {

    internal constructor(
        shareApiClient: ShareApiClient,
        glucoseDao: GlucoseDao,
        credentialStore: DexcomCredentialStore,
        nowMillis: () -> Long = System::currentTimeMillis
    ) : this(
        primarySource = ShareSource(shareApiClient, credentialStore),
        glucoseDao = glucoseDao,
        fallbackSource = null,
        fallbackConfigProvider = DisabledNightscoutFallbackConfigProvider(),
        nowMillis = nowMillis
    )

    @Inject
    constructor(
        shareSource: ShareSource,
        nightscoutSource: NightscoutSource,
        fallbackConfigProvider: NightscoutFallbackConfigProvider,
        glucoseDao: GlucoseDao
    ) : this(
        primarySource = shareSource,
        glucoseDao = glucoseDao,
        fallbackSource = nightscoutSource,
        fallbackConfigProvider = fallbackConfigProvider,
        nowMillis = System::currentTimeMillis
    )

    private val refreshMutex = Mutex()
    private val _lastSuccessfulPoll = MutableStateFlow<Long?>(null)
    private val _activeSource = MutableStateFlow<GlucoseDataSource?>(null)
    private val _nightscoutTimestamps = MutableStateFlow<Set<Long>>(emptySet())

    override val lastSuccessfulPoll: StateFlow<Long?> = _lastSuccessfulPoll.asStateFlow()
    override val activeSource: StateFlow<GlucoseDataSource?> = _activeSource.asStateFlow()

    override fun observeLatest(): Flow<GlucoseReading?> =
        combine(glucoseDao.getLatest(), _nightscoutTimestamps) { entity, nightscoutTimestamps ->
            entity?.toDomainWithSource(nightscoutTimestamps)
        }

    override suspend fun getHistory(hours: Int): List<GlucoseReading> {
        if (hours <= 0) return emptyList()
        val sinceTimestamp = nowMillis() - hours.toLong() * MILLIS_PER_HOUR
        val nightscoutTimestamps = _nightscoutTimestamps.value
        return glucoseDao.getSince(sinceTimestamp).first().map { entity ->
            entity.toDomainWithSource(nightscoutTimestamps)
        }
    }

    override suspend fun refresh(): GlucoseRefreshResult = refreshMutex.withLock {
        try {
            val shareResult = primarySource.fetchLatest()
            val fallbackSettings = fallbackConfigProvider.getFallbackSettings()
            val activeFallback = if (fallbackSettings.isActive) fallbackSource else null

            if (shareResult.isSuccess) {
                val shareReadings = shareResult.getOrThrow()
                    .map { it.copy(source = GlucoseDataSource.SHARE) }
                val bestShareTimestamp = shareReadings.maxOfOrNull { it.timestamp }
                val staleThresholdMillis =
                    fallbackSettings.clampedStaleThresholdMinutes.toLong() * MILLIS_PER_MINUTE
                val isShareStale = bestShareTimestamp == null ||
                    (nowMillis() - bestShareTimestamp) > staleThresholdMillis

                if (!isShareStale || activeFallback == null) {
                    return@withLock handleSuccessfulFetch(
                        readings = shareReadings,
                        winningSource = GlucoseDataSource.SHARE
                    )
                }

                logDebug("Dexcom Share reading missing or stale; attempting Nightscout fallback")
                val nightscoutResult = activeFallback.fetchLatest()
                if (nightscoutResult.isSuccess) {
                    val nightscoutReadings = nightscoutResult.getOrThrow()
                        .map { it.copy(source = GlucoseDataSource.NIGHTSCOUT) }
                    val bestNightscoutTimestamp = nightscoutReadings.maxOfOrNull { it.timestamp }

                    if (bestNightscoutTimestamp != null &&
                        (bestShareTimestamp == null || bestNightscoutTimestamp > bestShareTimestamp)
                    ) {
                        val merged = mergeReadingsPreferringShare(
                            shareReadings = shareReadings,
                            nightscoutReadings = nightscoutReadings
                        )
                        return@withLock handleSuccessfulFetch(
                            readings = merged,
                            winningSource = GlucoseDataSource.NIGHTSCOUT
                        )
                    }
                } else {
                    val nsError = nightscoutResult.exceptionOrNull()
                    logWarn(
                        "Nightscout fallback failed while Share was stale " +
                            "(${nsError?.javaClass?.simpleName}); keeping Share result"
                    )
                }

                return@withLock handleSuccessfulFetch(
                    readings = shareReadings,
                    winningSource = GlucoseDataSource.SHARE
                )
            }

            val shareError = shareResult.exceptionOrNull()
                ?: IllegalStateException("Dexcom Share request failed")

            if (activeFallback == null) {
                return@withLock mapFailure(shareError)
            }

            logWarn(
                "Dexcom Share failed (${shareError.javaClass.simpleName}); attempting Nightscout fallback"
            )
            val nightscoutResult = activeFallback.fetchLatest()
            if (nightscoutResult.isSuccess) {
                val nightscoutReadings = nightscoutResult.getOrThrow()
                    .map { it.copy(source = GlucoseDataSource.NIGHTSCOUT) }
                if (nightscoutReadings.isNotEmpty()) {
                    return@withLock handleSuccessfulFetch(
                        readings = nightscoutReadings,
                        winningSource = GlucoseDataSource.NIGHTSCOUT
                    )
                }
                logWarn("Nightscout fallback returned no readings after Dexcom Share failure")
            } else {
                val nsError = nightscoutResult.exceptionOrNull()
                logWarn("Nightscout fallback also failed (${nsError?.javaClass?.simpleName})")
            }

            mapFailure(shareError)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logWarn("Glucose refresh failed unexpectedly: ${e.javaClass.simpleName}")
            GlucoseRefreshResult.RequestFailed(
                reason = GlucoseRefreshFailureReason.UNKNOWN,
                message = "Unexpected glucose refresh failure (${e.javaClass.simpleName})",
                cause = null
            )
        }
    }

    private fun mergeReadingsPreferringShare(
        shareReadings: List<GlucoseReading>,
        nightscoutReadings: List<GlucoseReading>
    ): List<GlucoseReading> {
        val byTimestamp = LinkedHashMap<Long, GlucoseReading>(
            shareReadings.size + nightscoutReadings.size
        )
        nightscoutReadings.forEach { reading -> byTimestamp[reading.timestamp] = reading }
        // Share overwrites on timestamp tie so primary Share readings remain preferred.
        shareReadings.forEach { reading -> byTimestamp[reading.timestamp] = reading }
        return byTimestamp.values.sortedByDescending { it.timestamp }
    }

    private suspend fun handleSuccessfulFetch(
        readings: List<GlucoseReading>,
        winningSource: GlucoseDataSource
    ): GlucoseRefreshResult {
        val previousLatestTimestamp = glucoseDao.getLatest().first()?.timestamp
        val polledAt = nowMillis()

        if (readings.isNotEmpty()) {
            glucoseDao.insertAll(readings.map { it.toEntity() })
        }
        val cutoff = polledAt - RETENTION_MILLIS
        glucoseDao.deleteOlderThan(cutoff)
        updateSourceProvenance(readings, cutoff)

        _lastSuccessfulPoll.value = polledAt
        _activeSource.value = winningSource

        val newReadings = if (previousLatestTimestamp == null) {
            readings
        } else {
            readings.filter { it.timestamp > previousLatestTimestamp }
        }

        val newestReading = newReadings.maxByOrNull { it.timestamp }
        return if (newestReading != null) {
            GlucoseRefreshResult.NewData(
                latestReading = newestReading,
                newReadingCount = newReadings.size,
                polledAtMillis = polledAt,
                source = winningSource
            )
        } else {
            GlucoseRefreshResult.NoNewData(
                polledAtMillis = polledAt,
                source = winningSource
            )
        }
    }

    private fun updateSourceProvenance(readings: List<GlucoseReading>, cutoffMillis: Long) {
        val updated = _nightscoutTimestamps.value
            .filterTo(HashSet()) { it >= cutoffMillis }

        for (reading in readings) {
            if (reading.source == GlucoseDataSource.NIGHTSCOUT) {
                updated.add(reading.timestamp)
            } else {
                updated.remove(reading.timestamp)
            }
        }
        _nightscoutTimestamps.value = updated
    }

    private fun GlucoseReadingEntity.toDomainWithSource(
        nightscoutTimestamps: Set<Long>
    ): GlucoseReading {
        val source = if (timestamp in nightscoutTimestamps) {
            GlucoseDataSource.NIGHTSCOUT
        } else {
            GlucoseDataSource.SHARE
        }
        return toDomain().copy(source = source)
    }

    private fun mapFailure(error: Throwable): GlucoseRefreshResult.RequestFailed {
        val reason = when (error) {
            is ShareApiException.NetworkException ->
                if (error.isTimeout) {
                    GlucoseRefreshFailureReason.NETWORK_TIMEOUT
                } else {
                    GlucoseRefreshFailureReason.NETWORK_ERROR
                }
            is ShareApiException.AuthenticationException ->
                GlucoseRefreshFailureReason.AUTHENTICATION_FAILED
            is ShareApiException.SessionExpiredException ->
                GlucoseRefreshFailureReason.SESSION_EXPIRED
            is ShareApiException.HttpErrorException ->
                GlucoseRefreshFailureReason.SERVER_ERROR
            is ShareApiException.ParseException ->
                GlucoseRefreshFailureReason.PARSE_ERROR
            else -> GlucoseRefreshFailureReason.UNKNOWN
        }

        val rawMessage = error.message?.takeIf { it.isNotBlank() } ?: "Dexcom Share request failed"
        val safeMessage = NightscoutSource.sanitizeSensitiveText(
            ShareApiClient.sanitizeSensitiveText(rawMessage)
        )
        return GlucoseRefreshResult.RequestFailed(
            reason = reason,
            message = safeMessage,
            cause = error
        )
    }

    private fun logDebug(message: String) {
        runCatching {
            Log.d(
                TAG,
                NightscoutSource.sanitizeSensitiveText(ShareApiClient.sanitizeSensitiveText(message))
            )
        }
    }

    private fun logWarn(message: String) {
        runCatching {
            Log.w(
                TAG,
                NightscoutSource.sanitizeSensitiveText(ShareApiClient.sanitizeSensitiveText(message))
            )
        }
    }

    companion object {
        private const val TAG = "GlucoseRepositoryImpl"
        private const val MILLIS_PER_MINUTE = 60L * 1000L
        private const val MILLIS_PER_HOUR = 60L * MILLIS_PER_MINUTE
        private const val RETENTION_MILLIS = 7L * 24L * MILLIS_PER_HOUR
    }
}
