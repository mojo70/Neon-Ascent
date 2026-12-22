package com.neon.ascent.core.data.glucose

import com.neon.ascent.core.domain.glucose.GlucoseDataSource
import com.neon.ascent.core.domain.glucose.GlucoseReading
import com.neon.ascent.core.domain.glucose.GlucoseSource
import com.neon.ascent.core.domain.glucose.GlucoseSubject
import com.neon.ascent.core.domain.glucose.NightscoutFallbackSettings
import com.neon.ascent.core.domain.glucose.Trend
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GlucoseSubjectSeparationTest {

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
            store.value.values.sortedWith(
                compareBy<GlucoseReadingEntity> { it.subjectId }.thenByDescending { it.timestamp }
            )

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

    private class MutableSource(
        var nextResult: Result<List<GlucoseReading>>
    ) : GlucoseSource {
        override suspend fun fetchLatest(): Result<List<GlucoseReading>> = nextResult
    }

    private class StaticFallbackConfigProvider(
        private val settings: NightscoutFallbackSettings
    ) : NightscoutFallbackConfigProvider {
        override suspend fun getFallbackSettings(): NightscoutFallbackSettings = settings
        override suspend fun getNightscoutConfigOrNull(): NightscoutConfig? =
            if (settings.isActive) NightscoutConfig(baseUrl = settings.baseUrl) else null
    }

    private val now = 1_750_000_000_000L
    private val minuteMs = 60_000L

    @Test
    fun readingsAtSameTimestamp_forSelfAndOther_remainStrictlyIsolated() = runBlocking {
        val dao = FakeGlucoseDao()
        val subjectStore = InMemoryGlucoseSubjectStore()
        val share = MutableSource(
            Result.success(
                listOf(
                    GlucoseReading(value = 104, timestamp = now - 5 * minuteMs, trend = Trend.Flat)
                )
            )
        )
        val repo = GlucoseRepositoryImpl(
            primarySource = share,
            glucoseDao = dao,
            subjectStore = subjectStore,
            nowMillis = { now }
        )

        // Fetch for SELF ("You")
        repo.refresh()

        // Switch active subject to OTHER ("Alex") and fetch at the exact same timestamp
        val alex = GlucoseSubject.other(displayName = "Alex", id = "other_alex")
        repo.setActiveSubject(alex)
        share.nextResult = Result.success(
            listOf(
                GlucoseReading(value = 186, timestamp = now - 5 * minuteMs, trend = Trend.Up)
            )
        )
        repo.refresh()

        val selfHistory = repo.observeHistoryForSubject(GlucoseSubject.SELF_SUBJECT_ID, now - 60 * minuteMs).first()
        val alexHistory = repo.observeHistoryForSubject(alex.id, now - 60 * minuteMs).first()

        assertEquals(1, selfHistory.size)
        assertEquals(104, selfHistory.single().value)
        assertEquals(GlucoseSubject.SELF_SUBJECT_ID, selfHistory.single().subjectId)

        assertEquals(1, alexHistory.size)
        assertEquals(186, alexHistory.single().value)
        assertEquals(alex.id, alexHistory.single().subjectId)

        // Active subject is Alex, so observeLatest() and observeHistory() reflect Alex only
        assertEquals(186, repo.observeLatest().first()?.value)
        assertEquals(listOf(186), repo.observeHistory(now - 60 * minuteMs).first().map { it.value })
    }

    @Test
    fun observeSubjects_placesSelfFirst_thenOtherAlphabetically() = runBlocking {
        val dao = FakeGlucoseDao()
        val subjectStore = InMemoryGlucoseSubjectStore()
        val share = MutableSource(
            Result.success(listOf(GlucoseReading(value = 110, timestamp = now - minuteMs, trend = Trend.Flat)))
        )
        val repo = GlucoseRepositoryImpl(
            primarySource = share,
            glucoseDao = dao,
            subjectStore = subjectStore,
            nowMillis = { now }
        )

        val zara = GlucoseSubject.other(displayName = "Zara", id = "other_zara")
        val alex = GlucoseSubject.other(displayName = "Alex", id = "other_alex")

        repo.setActiveSubject(zara)
        repo.setActiveSubject(alex)
        repo.setActiveSubject(GlucoseSubject.self())

        val subjects = repo.observeSubjects().first()
        assertEquals(listOf("You", "Alex", "Zara"), subjects.map { it.resolvedDisplayName })
    }

    @Test
    fun nightscoutProvenance_persistsInRoomAcrossColdRestart() = runBlocking {
        val dao = FakeGlucoseDao()
        val subjectStore = InMemoryGlucoseSubjectStore()
        val dayMs = 24L * 60L * 60L * 1000L

        val share = MutableSource(
            Result.success(
                listOf(
                    GlucoseReading(value = 112, timestamp = now - 2 * dayMs, trend = Trend.Flat)
                )
            )
        )
        val nightscout = MutableSource(
            Result.success(
                listOf(
                    GlucoseReading(value = 148, timestamp = now - dayMs, trend = Trend.Up)
                )
            )
        )
        val enabledFallback = StaticFallbackConfigProvider(
            NightscoutFallbackSettings(
                enabled = true,
                baseUrl = "https://ns.example.com",
                staleThresholdMinutes = 15
            )
        )

        val firstSessionRepo = GlucoseRepositoryImpl(
            primarySource = share,
            glucoseDao = dao,
            fallbackSource = nightscout,
            fallbackConfigProvider = enabledFallback,
            provenanceStore = NoOpGlucoseSourceProvenanceStore,
            subjectStore = subjectStore,
            nowMillis = { now - 2 * dayMs }
        )

        // First fetch from Share
        firstSessionRepo.refresh()

        // Next day Share fails, Nightscout succeeds
        share.nextResult = Result.failure(ShareApiException.NetworkException("Share offline", isTimeout = false))
        val secondRefreshRepo = GlucoseRepositoryImpl(
            primarySource = share,
            glucoseDao = dao,
            fallbackSource = nightscout,
            fallbackConfigProvider = enabledFallback,
            provenanceStore = NoOpGlucoseSourceProvenanceStore,
            subjectStore = subjectStore,
            nowMillis = { now - dayMs }
        )
        secondRefreshRepo.refresh()

        // Simulate full cold restart: brand new repository instance, empty in-memory caches & NoOp provenance store
        val coldRestartRepo = GlucoseRepositoryImpl(
            primarySource = share,
            glucoseDao = dao,
            fallbackSource = nightscout,
            fallbackConfigProvider = enabledFallback,
            provenanceStore = NoOpGlucoseSourceProvenanceStore,
            subjectStore = subjectStore,
            nowMillis = { now }
        )

        val history = coldRestartRepo.observeHistoryForSubject(
            subjectId = GlucoseSubject.SELF_SUBJECT_ID,
            sinceTimestampMillis = now - 10 * dayMs
        ).first()

        assertEquals(2, history.size)
        val byValue = history.associateBy { it.value }
        assertEquals(GlucoseDataSource.SHARE, byValue.getValue(112).source)
        assertEquals(GlucoseDataSource.NIGHTSCOUT, byValue.getValue(148).source)
        assertTrue(byValue.getValue(148).timestamp > byValue.getValue(112).timestamp)
    }
}
