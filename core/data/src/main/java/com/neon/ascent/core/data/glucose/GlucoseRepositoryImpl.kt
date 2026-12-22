package com.neon.ascent.core.data.glucose

import android.util.Log
import com.neon.ascent.core.domain.glucose.GlucoseDataSource
import com.neon.ascent.core.domain.glucose.GlucoseReading
import com.neon.ascent.core.domain.glucose.GlucoseRefreshFailureReason
import com.neon.ascent.core.domain.glucose.GlucoseRefreshResult
import com.neon.ascent.core.domain.glucose.GlucoseRepository
import com.neon.ascent.core.domain.glucose.GlucoseSource
import com.neon.ascent.core.domain.glucose.GlucoseSubject
import com.neon.ascent.core.domain.glucose.NightscoutFallbackFailureReason
import com.neon.ascent.core.domain.glucose.NightscoutFallbackStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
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
 *    provenance flag that survives process restarts via [GlucoseSourceProvenanceStore].
 * 4. Record background Nightscout fallback outcomes in [fallbackStatus] so the UI can surface
 *    auth/reachability errors clearly without logging secrets.
 *
 * Room remains the single source of truth for all observations and history queries.
 * Concurrent [refresh] calls are serialized to avoid duplicate re-authentication storms.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class GlucoseRepositoryImpl internal constructor(
    private val primarySource: GlucoseSource,
    private val glucoseDao: GlucoseDao,
    private val fallbackSource: GlucoseSource? = null,
    private val fallbackConfigProvider: NightscoutFallbackConfigProvider = DisabledNightscoutFallbackConfigProvider(),
    private val provenanceStore: GlucoseSourceProvenanceStore = NoOpGlucoseSourceProvenanceStore,
    private val subjectStore: GlucoseSubjectStore = InMemoryGlucoseSubjectStore(),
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
        provenanceStore = NoOpGlucoseSourceProvenanceStore,
        subjectStore = InMemoryGlucoseSubjectStore(),
        nowMillis = nowMillis
    )

    @Inject
    constructor(
        shareSource: ShareSource,
        nightscoutSource: NightscoutSource,
        fallbackConfigProvider: NightscoutFallbackConfigProvider,
        provenanceStore: GlucoseSourceProvenanceStore,
        subjectStore: GlucoseSubjectStore,
        glucoseDao: GlucoseDao
    ) : this(
        primarySource = shareSource,
        glucoseDao = glucoseDao,
        fallbackSource = nightscoutSource,
        fallbackConfigProvider = fallbackConfigProvider,
        provenanceStore = provenanceStore,
        subjectStore = subjectStore,
        nowMillis = System::currentTimeMillis
    )

    private val refreshMutex = Mutex()
    private val _lastSuccessfulPoll = MutableStateFlow<Long?>(null)
    private val _activeSource = MutableStateFlow<GlucoseDataSource?>(null)
    private val _fallbackStatus = MutableStateFlow<NightscoutFallbackStatus>(NightscoutFallbackStatus.Idle)
    private val _nightscoutTimestamps = MutableStateFlow<Set<Long>>(emptySet())
    private val _shareTimestamps = MutableStateFlow<Set<Long>>(emptySet())

    override val lastSuccessfulPoll: StateFlow<Long?> = _lastSuccessfulPoll.asStateFlow()
    override val activeSource: StateFlow<GlucoseDataSource?> = _activeSource.asStateFlow()
    override val fallbackStatus: StateFlow<NightscoutFallbackStatus> = _fallbackStatus.asStateFlow()

    override fun clearFallbackStatus() {
        _fallbackStatus.value = NightscoutFallbackStatus.Idle
    }

    override fun observeSubjects(): Flow<List<GlucoseSubject>> =
        combine(
            glucoseDao.observeSubjects(),
            subjectStore.activeSubject,
        ) { storedEntities, active ->
            val byId = LinkedHashMap<String, GlucoseSubject>()
            storedEntities.forEach { entity ->
                val subject = entity.toDomain()
                byId[subject.id] = subject
            }
            byId[active.id] = active
            byId.values.sortedWith(GlucoseSubject.Comparator)
        }

    override fun observeActiveSubject(): Flow<GlucoseSubject> = subjectStore.activeSubject

    override suspend fun setActiveSubject(subject: GlucoseSubject) {
        glucoseDao.upsertSubject(subject.toEntity(createdAt = nowMillis()))
        subjectStore.setActiveSubject(subject)
    }

    override fun observeLatest(): Flow<GlucoseReading?> =
        subjectStore.activeSubject.flatMapLatest { subject ->
            observeLatestForSubject(subject.id)
        }

    override fun observeLatestForSubject(subjectId: String): Flow<GlucoseReading?> =
        combine(
            glucoseDao.getLatestForSubject(subjectId),
            _nightscoutTimestamps,
            _shareTimestamps,
            provenanceStore.provenance,
        ) { entity, nightscoutTimestamps, shareTimestamps, persisted ->
            if (_activeSource.value == null && persisted.activeSource != null) {
                _activeSource.value = persisted.activeSource
            }
            entity?.toDomainWithSource(
                nightscoutTimestamps = nightscoutTimestamps,
                shareTimestamps = shareTimestamps,
                persisted = persisted,
            )
        }

    override fun observeHistory(sinceTimestampMillis: Long): Flow<List<GlucoseReading>> =
        subjectStore.activeSubject.flatMapLatest { subject ->
            observeHistoryForSubject(subject.id, sinceTimestampMillis)
        }

    override fun observeHistoryForSubject(
        subjectId: String,
        sinceTimestampMillis: Long,
    ): Flow<List<GlucoseReading>> =
        combine(
            glucoseDao.getSinceForSubject(subjectId, sinceTimestampMillis),
            _nightscoutTimestamps,
            _shareTimestamps,
            provenanceStore.provenance,
        ) { entities, nightscoutTimestamps, shareTimestamps, persisted ->
            entities.map { entity ->
                entity.toDomainWithSource(
                    nightscoutTimestamps = nightscoutTimestamps,
                    shareTimestamps = shareTimestamps,
                    persisted = persisted,
                )
            }
        }

    override suspend fun getHistory(hours: Int): List<GlucoseReading> {
        if (hours <= 0) return emptyList()
        val sinceTimestamp = nowMillis() - hours.toLong() * MILLIS_PER_HOUR
        val activeSubjectId = subjectStore.activeSubject.first().id
        val nightscoutTimestamps = _nightscoutTimestamps.value
        val shareTimestamps = _shareTimestamps.value
        val persisted = provenanceStore.provenance.first()
        return glucoseDao.getSinceForSubject(activeSubjectId, sinceTimestamp).first().map { entity ->
            entity.toDomainWithSource(
                nightscoutTimestamps = nightscoutTimestamps,
                shareTimestamps = shareTimestamps,
                persisted = persisted,
            )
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
                    _fallbackStatus.value = NightscoutFallbackStatus.Succeeded(
                        readingCount = nightscoutReadings.size,
                        atMillis = nowMillis()
                    )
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
                    _fallbackStatus.value = mapNightscoutFallbackFailure(nsError, nowMillis())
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
                _fallbackStatus.value = NightscoutFallbackStatus.Succeeded(
                    readingCount = nightscoutReadings.size,
                    atMillis = nowMillis()
                )
                if (nightscoutReadings.isNotEmpty()) {
                    return@withLock handleSuccessfulFetch(
                        readings = nightscoutReadings,
                        winningSource = GlucoseDataSource.NIGHTSCOUT
                    )
                }
                logWarn("Nightscout fallback returned no readings after Dexcom Share failure")
            } else {
                val nsError = nightscoutResult.exceptionOrNull()
                _fallbackStatus.value = mapNightscoutFallbackFailure(nsError, nowMillis())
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
        val activeSubject = subjectStore.activeSubject.first()
        val subjectReadings = readings.map { it.copy(subjectId = activeSubject.id) }
        val previousLatestTimestamp = glucoseDao.getLatestForSubject(activeSubject.id).first()?.timestamp
        val polledAt = nowMillis()

        glucoseDao.upsertSubject(activeSubject.toEntity(createdAt = polledAt))
        if (subjectReadings.isNotEmpty()) {
            glucoseDao.insertAll(subjectReadings.map { it.toEntity() })
        }
        val cutoff = polledAt - RETENTION_MILLIS
        glucoseDao.deleteOlderThanForSubject(activeSubject.id, cutoff)
        updateSourceProvenance(subjectReadings, winningSource, cutoff)

        _lastSuccessfulPoll.value = polledAt
        _activeSource.value = winningSource

        val newReadings = if (previousLatestTimestamp == null) {
            subjectReadings
        } else {
            subjectReadings.filter { it.timestamp > previousLatestTimestamp }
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

    private suspend fun updateSourceProvenance(
        readings: List<GlucoseReading>,
        winningSource: GlucoseDataSource,
        cutoffMillis: Long
    ) {
        val updatedNightscout = _nightscoutTimestamps.value
            .filterTo(HashSet()) { it >= cutoffMillis }
        val updatedShare = _shareTimestamps.value
            .filterTo(HashSet()) { it >= cutoffMillis }

        for (reading in readings) {
            if (reading.source == GlucoseDataSource.NIGHTSCOUT) {
                updatedNightscout.add(reading.timestamp)
                updatedShare.remove(reading.timestamp)
            } else {
                updatedShare.add(reading.timestamp)
                updatedNightscout.remove(reading.timestamp)
            }
        }
        _nightscoutTimestamps.value = updatedNightscout
        _shareTimestamps.value = updatedShare

        val newestNightscoutTs = if (winningSource == GlucoseDataSource.NIGHTSCOUT) {
            readings
                .filter { it.source == GlucoseDataSource.NIGHTSCOUT }
                .maxOfOrNull { it.timestamp }
        } else {
            null
        }
        provenanceStore.update(
            activeSource = winningSource,
            lastNightscoutReadingTimestamp = newestNightscoutTs,
        )
    }

    private fun GlucoseReadingEntity.toDomainWithSource(
        nightscoutTimestamps: Set<Long>,
        shareTimestamps: Set<Long>,
        persisted: PersistedGlucoseSourceProvenance,
    ): GlucoseReading {
        val domain = toDomain()
        val resolvedSource = when {
            timestamp in nightscoutTimestamps -> GlucoseDataSource.NIGHTSCOUT
            timestamp in shareTimestamps -> GlucoseDataSource.SHARE
            domain.source == GlucoseDataSource.NIGHTSCOUT -> GlucoseDataSource.NIGHTSCOUT
            persisted.activeSource == GlucoseDataSource.NIGHTSCOUT &&
                persisted.lastNightscoutReadingTimestamp == timestamp -> GlucoseDataSource.NIGHTSCOUT
            else -> domain.source
        }
        return domain.copy(source = resolvedSource)
    }

    private fun mapNightscoutFallbackFailure(
        error: Throwable?,
        atMillis: Long
    ): NightscoutFallbackStatus.Failed = when (error) {
        is NightscoutApiException.InvalidUrlException -> NightscoutFallbackStatus.Failed(
            reason = NightscoutFallbackFailureReason.INVALID_URL,
            atMillis = atMillis
        )

        is NightscoutApiException.AuthenticationException -> NightscoutFallbackStatus.Failed(
            reason = NightscoutFallbackFailureReason.UNAUTHORIZED,
            httpCode = error.httpCode,
            atMillis = atMillis
        )

        is NightscoutApiException.NetworkException -> NightscoutFallbackStatus.Failed(
            reason = if (error.isTimeout) {
                NightscoutFallbackFailureReason.TIMEOUT
            } else {
                NightscoutFallbackFailureReason.UNREACHABLE
            },
            atMillis = atMillis
        )

        is NightscoutApiException.HttpErrorException -> NightscoutFallbackStatus.Failed(
            reason = NightscoutFallbackFailureReason.SERVER_ERROR,
            httpCode = error.httpCode,
            atMillis = atMillis
        )

        is NightscoutApiException.ParseException -> NightscoutFallbackStatus.Failed(
            reason = NightscoutFallbackFailureReason.PARSE_ERROR,
            atMillis = atMillis
        )

        else -> NightscoutFallbackStatus.Failed(
            reason = NightscoutFallbackFailureReason.UNREACHABLE,
            atMillis = atMillis
        )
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
        private const val RETENTION_MILLIS = 90L * 24L * MILLIS_PER_HOUR
    }
}
