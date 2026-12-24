package com.neon.ascent.core.data.glucose

import android.util.Log
import com.neon.ascent.core.domain.glucose.AccountPollState
import com.neon.ascent.core.domain.glucose.GlucoseAccount
import com.neon.ascent.core.domain.glucose.GlucoseAccountRepository
import com.neon.ascent.core.domain.glucose.GlucoseDataSource
import com.neon.ascent.core.domain.glucose.GlucoseReading
import com.neon.ascent.core.domain.glucose.GlucoseRefreshFailureReason
import com.neon.ascent.core.domain.glucose.GlucoseRefreshResult
import com.neon.ascent.core.domain.glucose.GlucoseRepository
import com.neon.ascent.core.domain.glucose.GlucoseSource
import com.neon.ascent.core.domain.glucose.GlucoseSubject
import com.neon.ascent.core.domain.glucose.NightscoutFallbackFailureReason
import com.neon.ascent.core.domain.glucose.NightscoutFallbackSettings
import com.neon.ascent.core.domain.glucose.NightscoutFallbackStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Room-backed [GlucoseRepository] implementation synchronized from primary [ShareSource]
 * with optional [NightscoutSource] fallback.
 *
 * Strategy (applied independently per account in multi-account mode, or to the active subject
 * in legacy single-account mode):
 * 1. Always prefer Dexcom Share.
 * 2. When Nightscout fallback is enabled and configured for that account, query Nightscout only
 *    if Share fails or Share's newest reading is missing / older than the account's stale threshold.
 * 3. Persist and emit the best available reading (Share wins ties) strictly under the account's
 *    `subjectId`, with per-subject [GlucoseDataSource] provenance that survives process restarts.
 * 4. Isolate concurrency, failures, and Nightscout fallback status per account so a failure or
 *    stale reading on one account never delays or affects any other account.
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
    private val nowMillis: () -> Long = System::currentTimeMillis,
    private val accountRepository: GlucoseAccountRepository? = null,
    private val accountPrimarySourceFactory: ((GlucoseAccount) -> GlucoseSource)? = null,
    private val accountFallbackSourceFactory: ((GlucoseAccount) -> GlucoseSource?)? = null,
) : GlucoseRepository {

    internal constructor(
        shareApiClient: ShareApiClient,
        glucoseDao: GlucoseDao,
        credentialStore: DexcomCredentialStore,
        nowMillis: () -> Long = System::currentTimeMillis,
    ) : this(
        primarySource = ShareSource(shareApiClient, credentialStore),
        glucoseDao = glucoseDao,
        fallbackSource = null,
        fallbackConfigProvider = DisabledNightscoutFallbackConfigProvider(),
        provenanceStore = NoOpGlucoseSourceProvenanceStore,
        subjectStore = InMemoryGlucoseSubjectStore(),
        nowMillis = nowMillis,
    )

    @Inject
    constructor(
        shareSource: ShareSource,
        shareApiClient: ShareApiClient,
        nightscoutSource: NightscoutSource,
        fallbackConfigProvider: NightscoutFallbackConfigProvider,
        provenanceStore: GlucoseSourceProvenanceStore,
        subjectStore: GlucoseSubjectStore,
        glucoseDao: GlucoseDao,
        accountRepository: GlucoseAccountRepository,
        accountCredentialStore: GlucoseAccountCredentialStore,
    ) : this(
        primarySource = shareSource,
        glucoseDao = glucoseDao,
        fallbackSource = nightscoutSource,
        fallbackConfigProvider = fallbackConfigProvider,
        provenanceStore = provenanceStore,
        subjectStore = subjectStore,
        nowMillis = System::currentTimeMillis,
        accountRepository = accountRepository,
        accountPrimarySourceFactory = { account ->
            ShareSource(
                shareApiClient = shareApiClient,
                credentialStore = accountCredentialStore.dexcomStoreForAccount(account.id),
            )
        },
        accountFallbackSourceFactory = { account ->
            if (account.nightscout.isActive) {
                AccountNightscoutSource(
                    nightscoutSource = nightscoutSource,
                    accountId = account.id,
                    baseUrl = account.nightscout.baseUrl,
                    credentialStore = accountCredentialStore,
                )
            } else {
                null
            }
        },
    )

    private val refreshMutex = Mutex()
    private val accountMutexes = ConcurrentHashMap<String, Mutex>()
    private val _lastSuccessfulPoll = MutableStateFlow<Long?>(null)
    private val _activeSource = MutableStateFlow<GlucoseDataSource?>(null)
    private val _fallbackStatus = MutableStateFlow<NightscoutFallbackStatus>(NightscoutFallbackStatus.Idle)
    private val _accountPollStates = MutableStateFlow<Map<String, AccountPollState>>(emptyMap())
    private val _nightscoutProvenance = MutableStateFlow<Set<Pair<String, Long>>>(emptySet())
    private val _shareProvenance = MutableStateFlow<Set<Pair<String, Long>>>(emptySet())

    override val lastSuccessfulPoll: StateFlow<Long?> = _lastSuccessfulPoll.asStateFlow()
    override val activeSource: StateFlow<GlucoseDataSource?> = _activeSource.asStateFlow()
    override val fallbackStatus: StateFlow<NightscoutFallbackStatus> = _fallbackStatus.asStateFlow()
    override val accountPollStates: StateFlow<Map<String, AccountPollState>> =
        _accountPollStates.asStateFlow()

    override fun clearFallbackStatus() {
        _fallbackStatus.value = NightscoutFallbackStatus.Idle
    }

    override fun clearFallbackStatusForAccount(accountId: String) {
        val cleanId = accountId.trim()
        if (cleanId.isBlank()) return
        _accountPollStates.update { current ->
            val existing = current[cleanId] ?: return@update current
            current + (cleanId to existing.copy(fallbackStatus = NightscoutFallbackStatus.Idle))
        }
    }

    override fun observeSubjects(): Flow<List<GlucoseSubject>> =
        combine(
            glucoseDao.observeSubjects(),
            subjectStore.activeSubject,
            accountRepository?.observeAccounts() ?: flowOf(emptyList()),
        ) { storedEntities, active, accounts ->
            val byId = LinkedHashMap<String, GlucoseSubject>()
            storedEntities.forEach { entity ->
                val subject = entity.toDomain()
                byId[subject.id] = subject
            }
            accounts.forEach { account ->
                val subject = account.toGlucoseSubject()
                byId[subject.id] = subject
            }
            if (accounts.isEmpty() || active.id !in byId) {
                byId[active.id] = active
            }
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
            _nightscoutProvenance,
            _shareProvenance,
            provenanceStore.provenance,
        ) { entity, nightscoutProvenance, shareProvenance, persisted ->
            if (_activeSource.value == null && persisted.activeSource != null) {
                _activeSource.value = persisted.activeSource
            }
            entity?.toDomainWithSource(
                nightscoutProvenance = nightscoutProvenance,
                shareProvenance = shareProvenance,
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
            _nightscoutProvenance,
            _shareProvenance,
            provenanceStore.provenance,
        ) { entities, nightscoutProvenance, shareProvenance, persisted ->
            entities.map { entity ->
                entity.toDomainWithSource(
                    nightscoutProvenance = nightscoutProvenance,
                    shareProvenance = shareProvenance,
                    persisted = persisted,
                )
            }
        }

    override suspend fun getHistory(hours: Int): List<GlucoseReading> {
        if (hours <= 0) return emptyList()
        val sinceTimestamp = nowMillis() - hours.toLong() * MILLIS_PER_HOUR
        val activeSubjectId = subjectStore.activeSubject.first().id
        val nightscoutProvenance = _nightscoutProvenance.value
        val shareProvenance = _shareProvenance.value
        val persisted = provenanceStore.provenance.first()
        return glucoseDao.getSinceForSubject(activeSubjectId, sinceTimestamp).first().map { entity ->
            entity.toDomainWithSource(
                nightscoutProvenance = nightscoutProvenance,
                shareProvenance = shareProvenance,
                persisted = persisted,
            )
        }
    }

    override suspend fun refresh(): GlucoseRefreshResult {
        val repo = accountRepository
        if (repo != null && accountPrimarySourceFactory != null) {
            repo.ensureMigratedFromLegacySingleAccount()
            val activeSubject = subjectStore.activeSubject.first()
            val matchingAccount = repo.getAccountBySubjectId(activeSubject.id)
            if (matchingAccount != null) {
                return refreshAccount(matchingAccount)
            }
        }

        return refreshMutex.withLock {
            val activeSubject = subjectStore.activeSubject.first()
            val fallbackSettings = fallbackConfigProvider.getFallbackSettings()
            val activeFallback = if (fallbackSettings.isActive) fallbackSource else null
            executePollPipeline(
                primary = primarySource,
                fallback = activeFallback,
                fallbackSettings = fallbackSettings,
                targetSubject = activeSubject,
                accountId = null,
            )
        }
    }

    override suspend fun refreshAccount(account: GlucoseAccount): GlucoseRefreshResult {
        val mutex = accountMutexes.computeIfAbsent(account.id) { Mutex() }
        return mutex.withLock {
            val primary = accountPrimarySourceFactory?.invoke(account) ?: primarySource
            val fallback = if (account.nightscout.isActive) {
                accountFallbackSourceFactory?.invoke(account)
            } else {
                null
            }
            val result = executePollPipeline(
                primary = primary,
                fallback = fallback,
                fallbackSettings = account.nightscout,
                targetSubject = account.toGlucoseSubject(),
                accountId = account.id,
            )
            updateAccountRefreshResult(account.id, account.subjectId, result)
            result
        }
    }

    override suspend fun refreshAllEnabledAccounts(): Map<String, GlucoseRefreshResult> {
        val repo = accountRepository ?: return emptyMap()
        repo.ensureMigratedFromLegacySingleAccount()
        val enabledAccounts = repo.getAccounts().filter { it.enabled }
        if (enabledAccounts.isEmpty()) return emptyMap()

        return supervisorScope {
            enabledAccounts.map { account ->
                account.id to async {
                    try {
                        refreshAccount(account)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        logWarn(
                            "Unexpected refresh failure for account=${account.id} " +
                                "(${e.javaClass.simpleName})"
                        )
                        val failure = GlucoseRefreshResult.RequestFailed(
                            reason = GlucoseRefreshFailureReason.UNKNOWN,
                            message = "Unexpected glucose refresh failure (${e.javaClass.simpleName})",
                            cause = null,
                        )
                        updateAccountRefreshResult(account.id, account.subjectId, failure)
                        failure
                    }
                }
            }.associate { (accountId, deferred) -> accountId to deferred.await() }
        }
    }

    private suspend fun executePollPipeline(
        primary: GlucoseSource,
        fallback: GlucoseSource?,
        fallbackSettings: NightscoutFallbackSettings,
        targetSubject: GlucoseSubject,
        accountId: String?,
    ): GlucoseRefreshResult {
        val isActiveSubject = accountId == null || subjectStore.activeSubject.first().id == targetSubject.id
        return try {
            val shareResult = primary.fetchLatest()
            val activeFallback = if (fallbackSettings.isActive) fallback else null

            if (shareResult.isSuccess) {
                val shareReadings = shareResult.getOrThrow()
                    .map { it.copy(source = GlucoseDataSource.SHARE, subjectId = targetSubject.id) }
                val bestShareTimestamp = shareReadings.maxOfOrNull { it.timestamp }
                val staleThresholdMillis =
                    fallbackSettings.clampedStaleThresholdMinutes.toLong() * MILLIS_PER_MINUTE
                val isShareStale = bestShareTimestamp == null ||
                    (nowMillis() - bestShareTimestamp) > staleThresholdMillis

                if (!isShareStale || activeFallback == null) {
                    return handleSuccessfulFetch(
                        readings = shareReadings,
                        winningSource = GlucoseDataSource.SHARE,
                        targetSubject = targetSubject,
                        accountId = accountId,
                        mirrorLegacyState = isActiveSubject,
                    )
                }

                logDebug(
                    "Dexcom Share reading missing or stale for subject=${targetSubject.id}; " +
                        "attempting Nightscout fallback"
                )
                val nightscoutResult = activeFallback.fetchLatest()
                if (nightscoutResult.isSuccess) {
                    val nightscoutReadings = nightscoutResult.getOrThrow()
                        .map { it.copy(source = GlucoseDataSource.NIGHTSCOUT, subjectId = targetSubject.id) }
                    recordFallbackStatus(
                        status = NightscoutFallbackStatus.Succeeded(
                            readingCount = nightscoutReadings.size,
                            atMillis = nowMillis(),
                        ),
                        accountId = accountId,
                        subjectId = targetSubject.id,
                        mirrorLegacyState = isActiveSubject,
                    )
                    val bestNightscoutTimestamp = nightscoutReadings.maxOfOrNull { it.timestamp }

                    if (bestNightscoutTimestamp != null &&
                        (bestShareTimestamp == null || bestNightscoutTimestamp > bestShareTimestamp)
                    ) {
                        val merged = mergeReadingsPreferringShare(
                            shareReadings = shareReadings,
                            nightscoutReadings = nightscoutReadings,
                        )
                        return handleSuccessfulFetch(
                            readings = merged,
                            winningSource = GlucoseDataSource.NIGHTSCOUT,
                            targetSubject = targetSubject,
                            accountId = accountId,
                            mirrorLegacyState = isActiveSubject,
                        )
                    }
                } else {
                    val nsError = nightscoutResult.exceptionOrNull()
                    recordFallbackStatus(
                        status = mapNightscoutFallbackFailure(nsError, nowMillis()),
                        accountId = accountId,
                        subjectId = targetSubject.id,
                        mirrorLegacyState = isActiveSubject,
                    )
                    logWarn(
                        "Nightscout fallback failed while Share was stale for subject=${targetSubject.id} " +
                            "(${nsError?.javaClass?.simpleName}); keeping Share result"
                    )
                }

                return handleSuccessfulFetch(
                    readings = shareReadings,
                    winningSource = GlucoseDataSource.SHARE,
                    targetSubject = targetSubject,
                    accountId = accountId,
                    mirrorLegacyState = isActiveSubject,
                )
            }

            val shareError = shareResult.exceptionOrNull()
                ?: IllegalStateException("Dexcom Share request failed")

            if (activeFallback == null) {
                return mapFailure(shareError)
            }

            logWarn(
                "Dexcom Share failed for subject=${targetSubject.id} " +
                    "(${shareError.javaClass.simpleName}); attempting Nightscout fallback"
            )
            val nightscoutResult = activeFallback.fetchLatest()
            if (nightscoutResult.isSuccess) {
                val nightscoutReadings = nightscoutResult.getOrThrow()
                    .map { it.copy(source = GlucoseDataSource.NIGHTSCOUT, subjectId = targetSubject.id) }
                recordFallbackStatus(
                    status = NightscoutFallbackStatus.Succeeded(
                        readingCount = nightscoutReadings.size,
                        atMillis = nowMillis(),
                    ),
                    accountId = accountId,
                    subjectId = targetSubject.id,
                    mirrorLegacyState = isActiveSubject,
                )
                if (nightscoutReadings.isNotEmpty()) {
                    return handleSuccessfulFetch(
                        readings = nightscoutReadings,
                        winningSource = GlucoseDataSource.NIGHTSCOUT,
                        targetSubject = targetSubject,
                        accountId = accountId,
                        mirrorLegacyState = isActiveSubject,
                    )
                }
                logWarn(
                    "Nightscout fallback returned no readings after Dexcom Share failure " +
                        "for subject=${targetSubject.id}"
                )
            } else {
                val nsError = nightscoutResult.exceptionOrNull()
                recordFallbackStatus(
                    status = mapNightscoutFallbackFailure(nsError, nowMillis()),
                    accountId = accountId,
                    subjectId = targetSubject.id,
                    mirrorLegacyState = isActiveSubject,
                )
                logWarn(
                    "Nightscout fallback also failed for subject=${targetSubject.id} " +
                        "(${nsError?.javaClass?.simpleName})"
                )
            }

            mapFailure(shareError)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logWarn(
                "Glucose refresh failed unexpectedly for subject=${targetSubject.id}: " +
                    e.javaClass.simpleName
            )
            GlucoseRefreshResult.RequestFailed(
                reason = GlucoseRefreshFailureReason.UNKNOWN,
                message = "Unexpected glucose refresh failure (${e.javaClass.simpleName})",
                cause = null,
            )
        }
    }

    private fun mergeReadingsPreferringShare(
        shareReadings: List<GlucoseReading>,
        nightscoutReadings: List<GlucoseReading>,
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
        winningSource: GlucoseDataSource,
        targetSubject: GlucoseSubject,
        accountId: String?,
        mirrorLegacyState: Boolean,
    ): GlucoseRefreshResult {
        val subjectReadings = readings.map { it.copy(subjectId = targetSubject.id) }
        val previousLatestTimestamp = glucoseDao.getLatestForSubject(targetSubject.id).first()?.timestamp
        val polledAt = nowMillis()

        glucoseDao.upsertSubject(targetSubject.toEntity(createdAt = polledAt))
        if (subjectReadings.isNotEmpty()) {
            glucoseDao.insertAll(subjectReadings.map { it.toEntity() })
        }
        val cutoff = polledAt - RETENTION_MILLIS
        glucoseDao.deleteOlderThanForSubject(targetSubject.id, cutoff)
        updateSourceProvenance(
            subjectId = targetSubject.id,
            readings = subjectReadings,
            winningSource = winningSource,
            cutoffMillis = cutoff,
            mirrorLegacyProvenance = mirrorLegacyState,
        )

        if (accountId != null) {
            _accountPollStates.update { current ->
                val existing = current[accountId] ?: AccountPollState(
                    accountId = accountId,
                    subjectId = targetSubject.id,
                )
                current + (
                    accountId to existing.copy(
                        subjectId = targetSubject.id,
                        lastSuccessfulPollMillis = polledAt,
                        activeSource = winningSource,
                    )
                )
            }
        }

        if (mirrorLegacyState) {
            _lastSuccessfulPoll.value = polledAt
            _activeSource.value = winningSource
        }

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
                source = winningSource,
            )
        } else {
            GlucoseRefreshResult.NoNewData(
                polledAtMillis = polledAt,
                source = winningSource,
            )
        }
    }

    private fun recordFallbackStatus(
        status: NightscoutFallbackStatus,
        accountId: String?,
        subjectId: String,
        mirrorLegacyState: Boolean,
    ) {
        if (accountId != null) {
            _accountPollStates.update { current ->
                val existing = current[accountId] ?: AccountPollState(
                    accountId = accountId,
                    subjectId = subjectId,
                )
                current + (
                    accountId to existing.copy(
                        subjectId = subjectId,
                        fallbackStatus = status,
                    )
                )
            }
        }
        if (mirrorLegacyState) {
            _fallbackStatus.value = status
        }
    }

    private fun updateAccountRefreshResult(
        accountId: String,
        subjectId: String,
        result: GlucoseRefreshResult,
    ) {
        _accountPollStates.update { current ->
            val existing = current[accountId] ?: AccountPollState(
                accountId = accountId,
                subjectId = subjectId,
            )
            current + (
                accountId to existing.copy(
                    subjectId = subjectId,
                    lastRefreshResult = result,
                )
            )
        }
    }

    private suspend fun updateSourceProvenance(
        subjectId: String,
        readings: List<GlucoseReading>,
        winningSource: GlucoseDataSource,
        cutoffMillis: Long,
        mirrorLegacyProvenance: Boolean,
    ) {
        _nightscoutProvenance.update { current ->
            val updated = current
                .filterTo(HashSet()) { (subj, ts) -> subj != subjectId || ts >= cutoffMillis }
            for (reading in readings) {
                val key = subjectId to reading.timestamp
                if (reading.source == GlucoseDataSource.NIGHTSCOUT) {
                    updated.add(key)
                } else {
                    updated.remove(key)
                }
            }
            updated
        }
        _shareProvenance.update { current ->
            val updated = current
                .filterTo(HashSet()) { (subj, ts) -> subj != subjectId || ts >= cutoffMillis }
            for (reading in readings) {
                val key = subjectId to reading.timestamp
                if (reading.source == GlucoseDataSource.SHARE) {
                    updated.add(key)
                } else {
                    updated.remove(key)
                }
            }
            updated
        }

        if (mirrorLegacyProvenance) {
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
    }

    private fun GlucoseReadingEntity.toDomainWithSource(
        nightscoutProvenance: Set<Pair<String, Long>>,
        shareProvenance: Set<Pair<String, Long>>,
        persisted: PersistedGlucoseSourceProvenance,
    ): GlucoseReading {
        val domain = toDomain()
        val key = domain.subjectId to timestamp
        val resolvedSource = when {
            key in nightscoutProvenance -> GlucoseDataSource.NIGHTSCOUT
            key in shareProvenance -> GlucoseDataSource.SHARE
            domain.source == GlucoseDataSource.NIGHTSCOUT -> GlucoseDataSource.NIGHTSCOUT
            persisted.activeSource == GlucoseDataSource.NIGHTSCOUT &&
                persisted.lastNightscoutReadingTimestamp == timestamp -> GlucoseDataSource.NIGHTSCOUT
            else -> domain.source
        }
        return domain.copy(source = resolvedSource)
    }

    private fun mapNightscoutFallbackFailure(
        error: Throwable?,
        atMillis: Long,
    ): NightscoutFallbackStatus.Failed = when (error) {
        is NightscoutApiException.InvalidUrlException -> NightscoutFallbackStatus.Failed(
            reason = NightscoutFallbackFailureReason.INVALID_URL,
            atMillis = atMillis,
        )

        is NightscoutApiException.AuthenticationException -> NightscoutFallbackStatus.Failed(
            reason = NightscoutFallbackFailureReason.UNAUTHORIZED,
            httpCode = error.httpCode,
            atMillis = atMillis,
        )

        is NightscoutApiException.NetworkException -> NightscoutFallbackStatus.Failed(
            reason = if (error.isTimeout) {
                NightscoutFallbackFailureReason.TIMEOUT
            } else {
                NightscoutFallbackFailureReason.UNREACHABLE
            },
            atMillis = atMillis,
        )

        is NightscoutApiException.HttpErrorException -> NightscoutFallbackStatus.Failed(
            reason = NightscoutFallbackFailureReason.SERVER_ERROR,
            httpCode = error.httpCode,
            atMillis = atMillis,
        )

        is NightscoutApiException.ParseException -> NightscoutFallbackStatus.Failed(
            reason = NightscoutFallbackFailureReason.PARSE_ERROR,
            atMillis = atMillis,
        )

        else -> NightscoutFallbackStatus.Failed(
            reason = NightscoutFallbackFailureReason.UNREACHABLE,
            atMillis = atMillis,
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
            cause = error,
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

    private class AccountNightscoutSource(
        private val nightscoutSource: NightscoutSource,
        private val accountId: String,
        private val baseUrl: String,
        private val credentialStore: GlucoseAccountCredentialStore,
    ) : GlucoseSource {
        override suspend fun fetchLatest(): Result<List<GlucoseReading>> =
            nightscoutSource.fetchLatest(
                NightscoutConfig(
                    baseUrl = baseUrl,
                    apiSecret = credentialStore.getNightscoutSecret(accountId),
                )
            )
    }

    companion object {
        private const val TAG = "GlucoseRepositoryImpl"
        private const val MILLIS_PER_MINUTE = 60L * 1000L
        private const val MILLIS_PER_HOUR = 60L * MILLIS_PER_MINUTE
        private const val RETENTION_MILLIS = 90L * 24L * MILLIS_PER_HOUR
    }
}
