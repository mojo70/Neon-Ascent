package com.neon.ascent.core.data.glucose

import com.neon.ascent.core.domain.glucose.GlucoseDataSource
import com.neon.ascent.core.domain.glucose.GlucoseReading
import com.neon.ascent.core.domain.glucose.GlucoseRefreshFailureReason
import com.neon.ascent.core.domain.glucose.GlucoseRefreshResult
import com.neon.ascent.core.domain.glucose.GlucoseSource
import com.neon.ascent.core.domain.glucose.NightscoutFallbackFailureReason
import com.neon.ascent.core.domain.glucose.NightscoutFallbackSettings
import com.neon.ascent.core.domain.glucose.NightscoutFallbackStatus
import com.neon.ascent.core.domain.glucose.Trend
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GlucoseRepositoryFallbackTest {

    private class FakeGlucoseDao : GlucoseDao {
        private val store = MutableStateFlow<Map<Pair<String, Long>, GlucoseReadingEntity>>(emptyMap())
        private val subjects = MutableStateFlow<Map<String, GlucoseSubjectEntity>>(emptyMap())

        override suspend fun insert(reading: GlucoseReadingEntity) {
            store.value = store.value + ((reading.subjectId to reading.timestamp) to reading)
        }

        override suspend fun insertAll(readings: List<GlucoseReadingEntity>) {
            store.value = store.value + readings.associateBy { it.subjectId to it.timestamp }
        }

        override fun getLatest(): Flow<GlucoseReadingEntity?> =
            store.map { map -> map.values.maxByOrNull { it.timestamp } }

        override fun getLatestForSubject(subjectId: String): Flow<GlucoseReadingEntity?> =
            store.map { map ->
                map.values.filter { it.subjectId == subjectId }.maxByOrNull { it.timestamp }
            }

        override fun getSince(timestamp: Long): Flow<List<GlucoseReadingEntity>> =
            store.map { map ->
                map.values
                    .filter { it.timestamp >= timestamp }
                    .sortedByDescending { it.timestamp }
            }

        override fun getSinceForSubject(subjectId: String, timestamp: Long): Flow<List<GlucoseReadingEntity>> =
            store.map { map ->
                map.values
                    .filter { it.subjectId == subjectId && it.timestamp >= timestamp }
                    .sortedByDescending { it.timestamp }
            }

        override suspend fun deleteOlderThan(timestamp: Long) {
            store.value = store.value.filterKeys { it.second >= timestamp }
        }

        override suspend fun deleteOlderThanForSubject(subjectId: String, timestamp: Long) {
            store.value = store.value.filterKeys { (subj, ts) -> subj != subjectId || ts >= timestamp }
        }

        override suspend fun getAllReadings(): List<GlucoseReadingEntity> =
            store.value.values.sortedWith(compareBy<GlucoseReadingEntity> { it.subjectId }.thenByDescending { it.timestamp })

        override suspend fun clearAllReadings() {
            store.value = emptyMap()
        }

        override suspend fun upsertSubject(subject: GlucoseSubjectEntity) {
            subjects.value = subjects.value + (subject.id to subject)
        }

        override suspend fun upsertSubjects(subjects: List<GlucoseSubjectEntity>) {
            this.subjects.value = this.subjects.value + subjects.associateBy { it.id }
        }

        override fun observeSubjects(): Flow<List<GlucoseSubjectEntity>> =
            subjects.map { map ->
                map.values.sortedWith(
                    compareBy<GlucoseSubjectEntity> { if (it.type == "SELF") 0 else 1 }
                        .thenBy { it.displayName }
                )
            }

        override suspend fun getAllSubjects(): List<GlucoseSubjectEntity> =
            subjects.value.values.sortedWith(
                compareBy<GlucoseSubjectEntity> { if (it.type == "SELF") 0 else 1 }
                    .thenBy { it.displayName }
            )

        override suspend fun clearAllSubjects() {
            subjects.value = emptyMap()
        }
    }

    private class CountingSource(
        var nextResult: Result<List<GlucoseReading>>
    ) : GlucoseSource {
        var calls: Int = 0
            private set

        override suspend fun fetchLatest(): Result<List<GlucoseReading>> {
            calls++
            return nextResult
        }
    }

    private class StaticFallbackConfigProvider(
        var settings: NightscoutFallbackSettings
    ) : NightscoutFallbackConfigProvider {
        override suspend fun getFallbackSettings(): NightscoutFallbackSettings = settings

        override suspend fun getNightscoutConfigOrNull(): NightscoutConfig? =
            if (settings.isActive) NightscoutConfig(baseUrl = settings.baseUrl) else null
    }

    private val now = 1_700_010_000_000L
    private val minuteMs = 60_000L

    private fun enabledSettings(staleMinutes: Int = 15) = NightscoutFallbackSettings(
        enabled = true,
        baseUrl = "https://my-ns.example.com",
        staleThresholdMinutes = staleMinutes
    )

    @Test
    fun refresh_whenShareIsFresh_prefersShareAndNeverCallsNightscout() = runBlocking {
        val share = CountingSource(
            Result.success(
                listOf(GlucoseReading(value = 115, timestamp = now - 5 * minuteMs, trend = Trend.Flat))
            )
        )
        val nightscout = CountingSource(
            Result.success(
                listOf(GlucoseReading(value = 120, timestamp = now - minuteMs, trend = Trend.Up))
            )
        )
        val repo = GlucoseRepositoryImpl(
            primarySource = share,
            glucoseDao = FakeGlucoseDao(),
            fallbackSource = nightscout,
            fallbackConfigProvider = StaticFallbackConfigProvider(enabledSettings(staleMinutes = 15)),
            nowMillis = { now }
        )

        val result = repo.refresh()

        assertTrue(result is GlucoseRefreshResult.NewData)
        val newData = result as GlucoseRefreshResult.NewData
        assertEquals(115, newData.latestReading.value)
        assertEquals(GlucoseDataSource.SHARE, newData.source)
        assertEquals(GlucoseDataSource.SHARE, newData.latestReading.source)
        assertEquals(GlucoseDataSource.SHARE, repo.activeSource.value)
        assertEquals(1, share.calls)
        assertEquals(0, nightscout.calls)
        assertEquals(GlucoseDataSource.SHARE, repo.observeLatest().first()?.source)
    }

    @Test
    fun refresh_whenShareFailsAndNightscoutDisabled_preservesShareFailureWithoutCallingNightscout() = runBlocking {
        val share = CountingSource(
            Result.failure(ShareApiException.NetworkException("Share offline", isTimeout = false))
        )
        val nightscout = CountingSource(
            Result.success(
                listOf(GlucoseReading(value = 110, timestamp = now - minuteMs, trend = Trend.Flat))
            )
        )
        val repo = GlucoseRepositoryImpl(
            primarySource = share,
            glucoseDao = FakeGlucoseDao(),
            fallbackSource = nightscout,
            fallbackConfigProvider = StaticFallbackConfigProvider(
                NightscoutFallbackSettings(enabled = false, baseUrl = "https://my-ns.example.com")
            ),
            nowMillis = { now }
        )

        val result = repo.refresh()

        assertTrue(result is GlucoseRefreshResult.RequestFailed)
        assertEquals(
            GlucoseRefreshFailureReason.NETWORK_ERROR,
            (result as GlucoseRefreshResult.RequestFailed).reason
        )
        assertEquals(0, nightscout.calls)
        assertNull(repo.activeSource.value)
    }

    @Test
    fun refresh_whenShareFailsAndNightscoutEnabled_fallsBackToNightscoutAndTagsSource() = runBlocking {
        val share = CountingSource(
            Result.failure(ShareApiException.NetworkException("Share timeout", isTimeout = true))
        )
        val nightscout = CountingSource(
            Result.success(
                listOf(
                    GlucoseReading(
                        value = 132,
                        timestamp = now - 2 * minuteMs,
                        trend = Trend.FortyFiveUp,
                        source = GlucoseDataSource.NIGHTSCOUT
                    )
                )
            )
        )
        val repo = GlucoseRepositoryImpl(
            primarySource = share,
            glucoseDao = FakeGlucoseDao(),
            fallbackSource = nightscout,
            fallbackConfigProvider = StaticFallbackConfigProvider(enabledSettings()),
            nowMillis = { now }
        )

        val result = repo.refresh()

        assertTrue(result is GlucoseRefreshResult.NewData)
        val newData = result as GlucoseRefreshResult.NewData
        assertEquals(132, newData.latestReading.value)
        assertEquals(GlucoseDataSource.NIGHTSCOUT, newData.source)
        assertEquals(GlucoseDataSource.NIGHTSCOUT, newData.latestReading.source)
        assertEquals(GlucoseDataSource.NIGHTSCOUT, repo.activeSource.value)
        assertEquals(1, share.calls)
        assertEquals(1, nightscout.calls)

        val observed = repo.observeLatest().first()
        assertEquals(132, observed?.value)
        assertEquals(GlucoseDataSource.NIGHTSCOUT, observed?.source)
    }

    @Test
    fun refresh_whenShareFailsAndNightscoutReturnsEmptyOrFails_returnsPrimaryShareFailure() = runBlocking {
        val share = CountingSource(
            Result.failure(ShareApiException.HttpErrorException(503, message = "Share unavailable"))
        )
        val emptyNightscout = CountingSource(Result.success(emptyList()))
        val repoEmpty = GlucoseRepositoryImpl(
            primarySource = share,
            glucoseDao = FakeGlucoseDao(),
            fallbackSource = emptyNightscout,
            fallbackConfigProvider = StaticFallbackConfigProvider(enabledSettings()),
            nowMillis = { now }
        )

        val emptyResult = repoEmpty.refresh()
        assertTrue(emptyResult is GlucoseRefreshResult.RequestFailed)
        assertEquals(
            GlucoseRefreshFailureReason.SERVER_ERROR,
            (emptyResult as GlucoseRefreshResult.RequestFailed).reason
        )
        assertEquals(1, emptyNightscout.calls)

        val failingNightscout = CountingSource(
            Result.failure(NightscoutApiException.AuthenticationException(401, "Unauthorized"))
        )
        val repoFail = GlucoseRepositoryImpl(
            primarySource = share,
            glucoseDao = FakeGlucoseDao(),
            fallbackSource = failingNightscout,
            fallbackConfigProvider = StaticFallbackConfigProvider(enabledSettings()),
            nowMillis = { now }
        )

        val bothFailedResult = repoFail.refresh()
        assertTrue(bothFailedResult is GlucoseRefreshResult.RequestFailed)
        assertEquals(
            GlucoseRefreshFailureReason.SERVER_ERROR,
            (bothFailedResult as GlucoseRefreshResult.RequestFailed).reason
        )
        assertEquals(1, failingNightscout.calls)
    }

    @Test
    fun refresh_whenShareIsStaleAndNightscoutHasNewerReading_usesNightscoutAndMergesHistory() = runBlocking {
        val shareOldTs = now - 20 * minuteMs
        val nsFreshTs = now - 3 * minuteMs
        val share = CountingSource(
            Result.success(
                listOf(GlucoseReading(value = 104, timestamp = shareOldTs, trend = Trend.Flat))
            )
        )
        val nightscout = CountingSource(
            Result.success(
                listOf(
                    GlucoseReading(value = 128, timestamp = nsFreshTs, trend = Trend.Up),
                    GlucoseReading(value = 999, timestamp = shareOldTs, trend = Trend.DoubleUp)
                )
            )
        )
        val repo = GlucoseRepositoryImpl(
            primarySource = share,
            glucoseDao = FakeGlucoseDao(),
            fallbackSource = nightscout,
            fallbackConfigProvider = StaticFallbackConfigProvider(enabledSettings(staleMinutes = 15)),
            nowMillis = { now }
        )

        val result = repo.refresh()

        assertTrue(result is GlucoseRefreshResult.NewData)
        val newData = result as GlucoseRefreshResult.NewData
        assertEquals(128, newData.latestReading.value)
        assertEquals(nsFreshTs, newData.latestReading.timestamp)
        assertEquals(GlucoseDataSource.NIGHTSCOUT, newData.source)
        assertEquals(GlucoseDataSource.NIGHTSCOUT, repo.activeSource.value)

        val history = repo.getHistory(hours = 1)
        assertEquals(2, history.size)
        // Fresh reading came from Nightscout
        assertEquals(128, history[0].value)
        assertEquals(GlucoseDataSource.NIGHTSCOUT, history[0].source)
        // On timestamp tie, Share reading is preferred
        assertEquals(104, history[1].value)
        assertEquals(GlucoseDataSource.SHARE, history[1].source)
    }

    @Test
    fun refresh_whenShareIsStaleButNightscoutIsNotNewerOrFails_keepsShareResult() = runBlocking {
        val shareOldTs = now - 20 * minuteMs
        val share = CountingSource(
            Result.success(
                listOf(GlucoseReading(value = 108, timestamp = shareOldTs, trend = Trend.Flat))
            )
        )
        val olderNightscout = CountingSource(
            Result.success(
                listOf(GlucoseReading(value = 107, timestamp = shareOldTs, trend = Trend.Flat))
            )
        )
        val repoTie = GlucoseRepositoryImpl(
            primarySource = share,
            glucoseDao = FakeGlucoseDao(),
            fallbackSource = olderNightscout,
            fallbackConfigProvider = StaticFallbackConfigProvider(enabledSettings(staleMinutes = 15)),
            nowMillis = { now }
        )

        val tieResult = repoTie.refresh()
        assertTrue(tieResult is GlucoseRefreshResult.NewData)
        assertEquals(108, (tieResult as GlucoseRefreshResult.NewData).latestReading.value)
        assertEquals(GlucoseDataSource.SHARE, tieResult.source)
        assertEquals(1, olderNightscout.calls)

        val failingNightscout = CountingSource(
            Result.failure(NightscoutApiException.NetworkException("Timeout", isTimeout = true))
        )
        val repoNsFail = GlucoseRepositoryImpl(
            primarySource = share,
            glucoseDao = FakeGlucoseDao(),
            fallbackSource = failingNightscout,
            fallbackConfigProvider = StaticFallbackConfigProvider(enabledSettings(staleMinutes = 15)),
            nowMillis = { now }
        )

        val keepShareResult = repoNsFail.refresh()
        assertTrue(keepShareResult is GlucoseRefreshResult.NewData)
        assertEquals(108, (keepShareResult as GlucoseRefreshResult.NewData).latestReading.value)
        assertEquals(GlucoseDataSource.SHARE, keepShareResult.source)
    }

    @Test
    fun refresh_respectsConfiguredStaleThreshold_andSwitchesBackToShareOnRecovery() = runBlocking {
        val readingTs = now - 18 * minuteMs
        val share = CountingSource(
            Result.success(
                listOf(GlucoseReading(value = 111, timestamp = readingTs, trend = Trend.Flat))
            )
        )
        val nightscout = CountingSource(
            Result.success(
                listOf(GlucoseReading(value = 140, timestamp = now - 2 * minuteMs, trend = Trend.Up))
            )
        )
        val configProvider = StaticFallbackConfigProvider(enabledSettings(staleMinutes = 20))
        val repo = GlucoseRepositoryImpl(
            primarySource = share,
            glucoseDao = FakeGlucoseDao(),
            fallbackSource = nightscout,
            fallbackConfigProvider = configProvider,
            nowMillis = { now }
        )

        // 18 min old <= 20 min threshold -> Share is fresh, Nightscout not called
        val first = repo.refresh()
        assertTrue(first is GlucoseRefreshResult.NewData)
        assertEquals(GlucoseDataSource.SHARE, (first as GlucoseRefreshResult.NewData).source)
        assertEquals(0, nightscout.calls)

        // Lower threshold to 15 min -> 18 min > 15 min -> Nightscout fallback triggers
        configProvider.settings = enabledSettings(staleMinutes = 15)
        val second = repo.refresh()
        assertTrue(second is GlucoseRefreshResult.NewData)
        assertEquals(140, (second as GlucoseRefreshResult.NewData).latestReading.value)
        assertEquals(GlucoseDataSource.NIGHTSCOUT, second.source)
        assertEquals(GlucoseDataSource.NIGHTSCOUT, repo.observeLatest().first()?.source)
        assertEquals(1, nightscout.calls)

        // Share recovers with the fresh reading -> switches back to SHARE without calling Nightscout
        share.nextResult = Result.success(
            listOf(GlucoseReading(value = 140, timestamp = now - 2 * minuteMs, trend = Trend.Up))
        )
        val third = repo.refresh()
        assertTrue(third is GlucoseRefreshResult.NoNewData)
        assertEquals(GlucoseDataSource.SHARE, (third as GlucoseRefreshResult.NoNewData).source)
        assertEquals(GlucoseDataSource.SHARE, repo.activeSource.value)
        assertEquals(GlucoseDataSource.SHARE, repo.observeLatest().first()?.source)
        assertEquals(1, nightscout.calls)
    }

    @Test
    fun refresh_publishesBackgroundNightscoutFallbackStatus_onFailureAndSuccess() = runBlocking {
        val share = CountingSource(
            Result.failure(ShareApiException.NetworkException("Share offline"))
        )
        val nightscout = CountingSource(
            Result.failure(NightscoutApiException.AuthenticationException(401, "Unauthorized"))
        )
        val repo = GlucoseRepositoryImpl(
            primarySource = share,
            glucoseDao = FakeGlucoseDao(),
            fallbackSource = nightscout,
            fallbackConfigProvider = StaticFallbackConfigProvider(enabledSettings()),
            nowMillis = { now }
        )

        assertEquals(NightscoutFallbackStatus.Idle, repo.fallbackStatus.value)

        repo.refresh()
        val authStatus = repo.fallbackStatus.value
        assertTrue(authStatus is NightscoutFallbackStatus.Failed)
        assertEquals(
            NightscoutFallbackFailureReason.UNAUTHORIZED,
            (authStatus as NightscoutFallbackStatus.Failed).reason
        )
        assertEquals(401, authStatus.httpCode)

        nightscout.nextResult = Result.failure(
            NightscoutApiException.NetworkException("Read timed out", isTimeout = true)
        )
        repo.refresh()
        val timeoutStatus = repo.fallbackStatus.value as NightscoutFallbackStatus.Failed
        assertEquals(NightscoutFallbackFailureReason.TIMEOUT, timeoutStatus.reason)

        nightscout.nextResult = Result.success(
            listOf(GlucoseReading(value = 126, timestamp = now - minuteMs, trend = Trend.Flat))
        )
        repo.refresh()
        val successStatus = repo.fallbackStatus.value as NightscoutFallbackStatus.Succeeded
        assertEquals(1, successStatus.readingCount)

        repo.clearFallbackStatus()
        assertEquals(NightscoutFallbackStatus.Idle, repo.fallbackStatus.value)
    }

    @Test
    fun observeLatest_preservesNightscoutProvenanceAcrossColdRestart_andResetsWhenShareRecovers() = runBlocking {
        val sharedDao = FakeGlucoseDao()
        val persistedProvenance = object : GlucoseSourceProvenanceStore {
            private val state = MutableStateFlow(PersistedGlucoseSourceProvenance())
            override val provenance: Flow<PersistedGlucoseSourceProvenance> = state
            override suspend fun update(
                activeSource: GlucoseDataSource,
                lastNightscoutReadingTimestamp: Long?,
            ) {
                state.value = PersistedGlucoseSourceProvenance(
                    activeSource = activeSource,
                    lastNightscoutReadingTimestamp = lastNightscoutReadingTimestamp,
                )
            }
        }

        val nsTs = now - 2 * minuteMs
        val firstRepo = GlucoseRepositoryImpl(
            primarySource = CountingSource(Result.failure(ShareApiException.NetworkException("Down"))),
            glucoseDao = sharedDao,
            fallbackSource = CountingSource(
                Result.success(listOf(GlucoseReading(value = 135, timestamp = nsTs, trend = Trend.Up)))
            ),
            fallbackConfigProvider = StaticFallbackConfigProvider(enabledSettings()),
            provenanceStore = persistedProvenance,
            nowMillis = { now }
        )

        firstRepo.refresh()
        assertEquals(GlucoseDataSource.NIGHTSCOUT, firstRepo.observeLatest().first()?.source)

        // Simulate cold process restart: fresh GlucoseRepositoryImpl sharing only DAO + persisted provenance
        val shareRecoveredSource = CountingSource(
            Result.success(listOf(GlucoseReading(value = 135, timestamp = nsTs, trend = Trend.Up)))
        )
        val restartedRepo = GlucoseRepositoryImpl(
            primarySource = shareRecoveredSource,
            glucoseDao = sharedDao,
            fallbackSource = CountingSource(Result.success(emptyList())),
            fallbackConfigProvider = StaticFallbackConfigProvider(enabledSettings()),
            provenanceStore = persistedProvenance,
            nowMillis = { now }
        )

        val beforePollReading = restartedRepo.observeLatest().first()
        assertEquals(135, beforePollReading?.value)
        assertEquals(GlucoseDataSource.NIGHTSCOUT, beforePollReading?.source)
        assertEquals(GlucoseDataSource.NIGHTSCOUT, restartedRepo.activeSource.value)

        // Share recovers with the same reading -> provenance transitions back to SHARE and persists
        restartedRepo.refresh()
        assertEquals(GlucoseDataSource.SHARE, restartedRepo.activeSource.value)
        assertEquals(GlucoseDataSource.SHARE, restartedRepo.observeLatest().first()?.source)

        val thirdRepo = GlucoseRepositoryImpl(
            primarySource = shareRecoveredSource,
            glucoseDao = sharedDao,
            fallbackSource = CountingSource(Result.success(emptyList())),
            fallbackConfigProvider = StaticFallbackConfigProvider(enabledSettings()),
            provenanceStore = persistedProvenance,
            nowMillis = { now }
        )
        assertEquals(GlucoseDataSource.SHARE, thirdRepo.observeLatest().first()?.source)
    }

    @Test
    fun observeHistory_retainsAndReturnsThirtyDayShareAndNightscoutReadings() = runBlocking {
        val dao = FakeGlucoseDao()
        val dayMs = 24L * 60L * minuteMs
        val twentyDaysAgo = now - 20L * dayMs
        val shareStaleTs = now - 20L * minuteMs
        val nightscoutFreshTs = now - 2L * minuteMs

        // Seed a 20-day-old reading already persisted in Room (must survive retention pruning)
        dao.insert(
            GlucoseReadingEntity(
                timestamp = twentyDaysAgo,
                value = 98,
                trend = Trend.Flat.name
            )
        )

        val repo = GlucoseRepositoryImpl(
            primarySource = CountingSource(
                Result.success(
                    listOf(GlucoseReading(value = 112, timestamp = shareStaleTs, trend = Trend.Flat))
                )
            ),
            glucoseDao = dao,
            fallbackSource = CountingSource(
                Result.success(
                    listOf(GlucoseReading(value = 136, timestamp = nightscoutFreshTs, trend = Trend.FortyFiveUp))
                )
            ),
            fallbackConfigProvider = StaticFallbackConfigProvider(enabledSettings(staleMinutes = 15)),
            nowMillis = { now }
        )

        repo.refresh()

        val thirtyDaysAgo = now - 30L * dayMs
        val history = repo.observeHistory(thirtyDaysAgo).first()

        assertEquals(3, history.size)
        assertEquals(136, history[0].value)
        assertEquals(GlucoseDataSource.NIGHTSCOUT, history[0].source)
        assertEquals(112, history[1].value)
        assertEquals(GlucoseDataSource.SHARE, history[1].source)
        assertEquals(98, history[2].value)
        assertEquals(twentyDaysAgo, history[2].timestamp)
    }
}
