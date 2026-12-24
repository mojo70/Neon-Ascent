package com.neon.ascent.core.data.notifications

import com.neon.ascent.core.data.glucose.GlucoseDao
import com.neon.ascent.core.data.glucose.GlucoseReadingEntity
import com.neon.ascent.core.data.glucose.GlucoseRepositoryImpl
import com.neon.ascent.core.data.glucose.GlucoseSubjectEntity
import com.neon.ascent.core.data.glucose.InMemoryGlucoseSubjectStore
import com.neon.ascent.core.data.glucose.toEntity
import com.neon.ascent.core.domain.alarm.AlarmReason
import com.neon.ascent.core.domain.alarm.AlarmRule
import com.neon.ascent.core.domain.alarm.AlarmState
import com.neon.ascent.core.domain.glucose.GlucoseAccount
import com.neon.ascent.core.domain.glucose.GlucoseReading
import com.neon.ascent.core.domain.glucose.GlucoseSource
import com.neon.ascent.core.domain.glucose.GlucoseSubject
import com.neon.ascent.core.domain.glucose.GlucoseSubjectType
import com.neon.ascent.core.domain.glucose.Trend
import com.neon.ascent.core.domain.notifications.brief.BriefGlucoseSnapshotResolver
import com.neon.ascent.core.domain.notifications.models.GlucoseClauseTrigger
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class BriefGlucoseSnapshotResolverTest {

    private class FakeGlucoseDao : GlucoseDao {
        private val readings = MutableStateFlow<Map<Pair<String, Long>, GlucoseReadingEntity>>(emptyMap())
        private val subjects = MutableStateFlow<Map<String, GlucoseSubjectEntity>>(emptyMap())

        override suspend fun insert(reading: GlucoseReadingEntity) {
            readings.value = readings.value + ((reading.subjectId to reading.timestamp) to reading)
        }

        override suspend fun insertAll(readings: List<GlucoseReadingEntity>) {
            this.readings.value = this.readings.value + readings.associateBy { it.subjectId to it.timestamp }
        }

        override fun getLatest(): Flow<GlucoseReadingEntity?> =
            readings.map { map -> map.values.maxByOrNull { it.timestamp } }

        override fun getLatestForSubject(subjectId: String): Flow<GlucoseReadingEntity?> =
            readings.map { map ->
                map.values.filter { it.subjectId == subjectId }.maxByOrNull { it.timestamp }
            }

        override fun getSince(timestamp: Long): Flow<List<GlucoseReadingEntity>> =
            readings.map { map ->
                map.values.filter { it.timestamp >= timestamp }.sortedByDescending { it.timestamp }
            }

        override fun getSinceForSubject(subjectId: String, timestamp: Long): Flow<List<GlucoseReadingEntity>> =
            readings.map { map ->
                map.values
                    .filter { it.subjectId == subjectId && it.timestamp >= timestamp }
                    .sortedByDescending { it.timestamp }
            }

        override suspend fun deleteOlderThan(timestamp: Long) {
            readings.value = readings.value.filterKeys { it.second >= timestamp }
        }

        override suspend fun deleteOlderThanForSubject(subjectId: String, timestamp: Long) {
            readings.value = readings.value.filterKeys { (subj, ts) -> subj != subjectId || ts >= timestamp }
        }

        override suspend fun getAllReadings(): List<GlucoseReadingEntity> =
            readings.value.values.sortedWith(
                compareBy<GlucoseReadingEntity> { it.subjectId }.thenByDescending { it.timestamp }
            )

        override suspend fun clearAllReadings() {
            readings.value = emptyMap()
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

    private val emptySource = object : GlucoseSource {
        override suspend fun fetchLatest(): Result<List<GlucoseReading>> = Result.success(emptyList())
    }

    private val now = 1_750_000_000_000L
    private val minMs = 60_000L
    private val defaultRule = AlarmRule(
        highThreshold = 180,
        lowThreshold = 70,
        urgentLowThreshold = 55,
        noDataTimeoutMinutes = 20,
        enabled = true,
    )

    @Test
    fun resolveFromRepository_prefersFreshSelfOverOtherAndNeverMixesSubjects() = runBlocking {
        val dao = FakeGlucoseDao()
        val subjectStore = InMemoryGlucoseSubjectStore()
        val repo = GlucoseRepositoryImpl(
            primarySource = emptySource,
            glucoseDao = dao,
            subjectStore = subjectStore,
            nowMillis = { now },
        )

        val self = GlucoseSubject.self()
        val son = GlucoseSubject.other("Son")
        repo.setActiveSubject(self)
        repo.setActiveSubject(son)

        dao.insert(
            GlucoseReading(
                value = 62,
                timestamp = now - 3 * minMs,
                trend = Trend.Down,
                subjectId = self.id,
            ).toEntity()
        )
        dao.insert(
            GlucoseReading(
                value = 52,
                timestamp = now - 1 * minMs,
                trend = Trend.DoubleDown,
                subjectId = son.id,
            ).toEntity()
        )

        val clause = BriefGlucoseSnapshotResolver.resolveFromRepository(
            glucoseRepository = repo,
            followerEnabled = true,
            alarmRule = defaultRule,
            nowMillis = now,
        )

        assertNotNull(clause)
        assertEquals(GlucoseSubjectType.SELF, clause!!.subjectType)
        assertEquals("Glucose 62 ↓ low", clause.cardClauseText)
        assertEquals("Glucose 62 ↓", clause.shadeClauseText)
        assertFalse(clause.cardClauseText.contains("Son", ignoreCase = true))
    }

    @Test
    fun resolveFromRepository_fallsThroughToActiveOtherWhenSelfHasOnlyStaleData() = runBlocking {
        val dao = FakeGlucoseDao()
        val subjectStore = InMemoryGlucoseSubjectStore()
        val repo = GlucoseRepositoryImpl(
            primarySource = emptySource,
            glucoseDao = dao,
            subjectStore = subjectStore,
            nowMillis = { now },
        )

        val self = GlucoseSubject.self()
        val son = GlucoseSubject.other("Son")
        repo.setActiveSubject(self)
        repo.setActiveSubject(son)

        // Stale SELF reading (not active follower)
        dao.insert(
            GlucoseReading(
                value = 50,
                timestamp = now - 240 * minMs,
                trend = Trend.Down,
                subjectId = self.id,
            ).toEntity()
        )
        // Fresh active OTHER reading
        dao.insert(
            GlucoseReading(
                value = 54,
                timestamp = now - 2 * minMs,
                trend = Trend.Down,
                subjectId = son.id,
            ).toEntity()
        )

        val clause = BriefGlucoseSnapshotResolver.resolveFromRepository(
            glucoseRepository = repo,
            followerEnabled = true,
            alarmRule = defaultRule,
            nowMillis = now,
        )

        assertNotNull(clause)
        assertEquals(son.id, clause!!.subjectId)
        assertEquals(GlucoseClauseTrigger.URGENT_LOW, clause.trigger)
        assertEquals("Son's glucose 54 ↓ urgent low", clause.cardClauseText)
        assertEquals("Son's glucose 54 urgent low", clause.shadeClauseText)
    }

    @Test
    fun resolveFromRepository_gatesNoDataOnFollowerEnabled() = runBlocking {
        val dao = FakeGlucoseDao()
        val subjectStore = InMemoryGlucoseSubjectStore()
        val repo = GlucoseRepositoryImpl(
            primarySource = emptySource,
            glucoseDao = dao,
            subjectStore = subjectStore,
            nowMillis = { now },
        )

        val self = GlucoseSubject.self()
        repo.setActiveSubject(self)
        dao.insert(
            GlucoseReading(
                value = 110,
                timestamp = now - 25 * minMs,
                trend = Trend.Flat,
                subjectId = self.id,
            ).toEntity()
        )

        val whenFollowing = BriefGlucoseSnapshotResolver.resolveFromRepository(
            glucoseRepository = repo,
            followerEnabled = true,
            alarmRule = defaultRule,
            nowMillis = now,
        )
        assertNotNull(whenFollowing)
        assertEquals(GlucoseClauseTrigger.NO_DATA, whenFollowing!!.trigger)
        assertEquals("No glucose data 25 min", whenFollowing.shadeClauseText)

        val whenStopped = BriefGlucoseSnapshotResolver.resolveFromRepository(
            glucoseRepository = repo,
            followerEnabled = false,
            alarmRule = defaultRule,
            nowMillis = now,
        )
        assertNull(whenStopped)
    }

    @Test
    fun resolveFromRepository_respectsSnoozeStateWhenEvaluatingActiveAlarmPriority() = runBlocking {
        val dao = FakeGlucoseDao()
        val subjectStore = InMemoryGlucoseSubjectStore()
        val repo = GlucoseRepositoryImpl(
            primarySource = emptySource,
            glucoseDao = dao,
            subjectStore = subjectStore,
            nowMillis = { now },
        )

        val son = GlucoseSubject.other("Son")
        val maya = GlucoseSubject.other("Maya")
        repo.setActiveSubject(maya)
        repo.setActiveSubject(son) // Son is active follower with HIGH

        dao.insert(
            GlucoseReading(
                value = 215,
                timestamp = now - 2 * minMs,
                trend = Trend.Up,
                subjectId = son.id,
            ).toEntity()
        )
        dao.insert(
            GlucoseReading(
                value = 53,
                timestamp = now - 3 * minMs,
                trend = Trend.Down,
                subjectId = maya.id,
            ).toEntity()
        )

        // When Son's HIGH alarm is actively firing (not snoozed), active alarm wins
        val activeSon = BriefGlucoseSnapshotResolver.resolveFromRepository(
            glucoseRepository = repo,
            followerEnabled = true,
            alarmRule = defaultRule,
            activeAlarmState = AlarmState.Idle,
            nowMillis = now,
        )
        assertEquals(son.id, activeSon?.subjectId)

        // When Son's HIGH alarm is snoozed, hasActiveAlarm is suppressed so Maya's URGENT_LOW wins
        val snoozedSon = BriefGlucoseSnapshotResolver.resolveFromRepository(
            glucoseRepository = repo,
            followerEnabled = true,
            alarmRule = defaultRule,
            activeAlarmState = AlarmState.Snoozed(
                until = now + 10 * minMs,
                previousReason = AlarmReason.HIGH,
            ),
            nowMillis = now,
        )
        assertEquals(maya.id, snoozedSon?.subjectId)
        assertEquals(GlucoseClauseTrigger.URGENT_LOW, snoozedSon?.trigger)

        // Once snooze expires, Son's active alarm wins again
        val expiredSnooze = BriefGlucoseSnapshotResolver.resolveFromRepository(
            glucoseRepository = repo,
            followerEnabled = true,
            alarmRule = defaultRule,
            activeAlarmState = AlarmState.Snoozed(
                until = now - 1_000L,
                previousReason = AlarmReason.HIGH,
            ),
            nowMillis = now,
        )
        assertEquals(son.id, expiredSnooze?.subjectId)
    }

    @Test
    fun resolveFromPairs_multiAccountPrefersSelfAndNeverProducesMultiSubjectSentence() {
        val selfAccount = GlucoseAccount.self(
            enabled = true,
            thresholds = AlarmRule(highThreshold = 180, lowThreshold = 70, urgentLowThreshold = 55),
        )
        val mayaAccount = GlucoseAccount.other(
            displayName = "Maya",
            id = "acct_maya",
            enabled = true,
            thresholds = AlarmRule(highThreshold = 200, lowThreshold = 80, urgentLowThreshold = 55),
        )
        val selfReading = GlucoseReading(
            value = 195,
            timestamp = now - 2 * minMs,
            trend = Trend.Up,
            subjectId = selfAccount.subjectId,
        )
        val mayaUrgent = GlucoseReading(
            value = 51,
            timestamp = now - 1 * minMs,
            trend = Trend.DoubleDown,
            subjectId = mayaAccount.subjectId,
        )

        val clause = BriefGlucoseSnapshotResolver.resolveFromPairs(
            subjectReadings = listOf(
                selfAccount.toGlucoseSubject() to selfReading,
                mayaAccount.toGlucoseSubject() to mayaUrgent,
            ),
            activeSubject = mayaAccount.toGlucoseSubject(),
            followerEnabled = true,
            alarmRule = defaultRule,
            nowMillis = now,
            accounts = listOf(selfAccount, mayaAccount),
        )

        assertNotNull(clause)
        assertEquals(GlucoseSubjectType.SELF, clause!!.subjectType)
        assertEquals("Glucose 195 ↑ high", clause.cardClauseText)
        assertFalse(clause.cardClauseText.contains("Maya", ignoreCase = true))
        assertFalse(clause.shadeClauseText.contains("Maya", ignoreCase = true))
    }

    @Test
    fun resolveFromPairs_multiAccountWithoutSelfPicksOtherWithActiveAlarmUsingPerAccountThresholds() {
        val alexAccount = GlucoseAccount.other(
            displayName = "Alex",
            id = "acct_alex",
            enabled = true,
            thresholds = AlarmRule(highThreshold = 240, lowThreshold = 70, urgentLowThreshold = 55),
        )
        val mayaAccount = GlucoseAccount.other(
            displayName = "Maya",
            id = "acct_maya",
            enabled = true,
            thresholds = AlarmRule(highThreshold = 175, lowThreshold = 80, urgentLowThreshold = 60),
        )

        // Alex is 210 (in range under Alex's 240 high threshold); Maya is 182 (HIGH active alarm under Maya's 175 threshold)
        val clause = BriefGlucoseSnapshotResolver.resolveFromPairs(
            subjectReadings = listOf(
                alexAccount.toGlucoseSubject() to GlucoseReading(
                    value = 210,
                    timestamp = now - 1 * minMs,
                    trend = Trend.Flat,
                    subjectId = alexAccount.subjectId,
                ),
                mayaAccount.toGlucoseSubject() to GlucoseReading(
                    value = 182,
                    timestamp = now - 2 * minMs,
                    trend = Trend.Up,
                    subjectId = mayaAccount.subjectId,
                ),
            ),
            activeSubject = alexAccount.toGlucoseSubject(),
            followerEnabled = true,
            alarmRule = defaultRule,
            nowMillis = now,
            accounts = listOf(alexAccount, mayaAccount),
        )

        assertNotNull(clause)
        assertEquals(mayaAccount.subjectId, clause!!.subjectId)
        assertEquals(GlucoseClauseTrigger.HIGH, clause.trigger)
        assertEquals("Maya's glucose 182 ↑ high", clause.cardClauseText)
        assertFalse(clause.cardClauseText.contains("Alex", ignoreCase = true))
    }

    @Test
    fun resolveFromPairs_persistedSnoozeSuppressesSnoozedOtherAndFallsBackToUnsnoozedOther() {
        val alexAccount = GlucoseAccount.other(
            displayName = "Alex",
            id = "acct_alex",
            enabled = true,
            thresholds = defaultRule,
        )
        val mayaAccount = GlucoseAccount.other(
            displayName = "Maya",
            id = "acct_maya",
            enabled = true,
            thresholds = defaultRule,
        )

        val clause = BriefGlucoseSnapshotResolver.resolveFromPairs(
            subjectReadings = listOf(
                alexAccount.toGlucoseSubject() to GlucoseReading(
                    value = 50,
                    timestamp = now - 1 * minMs,
                    trend = Trend.DoubleDown,
                    subjectId = alexAccount.subjectId,
                ),
                mayaAccount.toGlucoseSubject() to GlucoseReading(
                    value = 64,
                    timestamp = now - 2 * minMs,
                    trend = Trend.Down,
                    subjectId = mayaAccount.subjectId,
                ),
            ),
            activeSubject = alexAccount.toGlucoseSubject(),
            followerEnabled = true,
            alarmRule = defaultRule,
            nowMillis = now,
            accounts = listOf(alexAccount, mayaAccount),
            snoozedAlarmsBySubjectId = mapOf(
                alexAccount.subjectId to AlarmState.Snoozed(
                    until = now + 10 * minMs,
                    previousReason = AlarmReason.URGENT_LOW,
                ),
            ),
        )

        assertNotNull(clause)
        assertEquals(mayaAccount.subjectId, clause!!.subjectId)
        assertEquals(GlucoseClauseTrigger.LOW, clause.trigger)
        assertEquals("Maya's glucose 64 ↓ low", clause.cardClauseText)
        assertFalse(clause.cardClauseText.contains("Alex", ignoreCase = true))
    }

    @Test
    fun resolveFromPairs_expiredPersistedSnoozeDoesNotSuppressAlarm() {
        val mayaAccount = GlucoseAccount.other(
            displayName = "Maya",
            id = "acct_maya",
            enabled = true,
            thresholds = defaultRule,
        )

        val clause = BriefGlucoseSnapshotResolver.resolveFromPairs(
            subjectReadings = listOf(
                mayaAccount.toGlucoseSubject() to GlucoseReading(
                    value = 52,
                    timestamp = now - 1 * minMs,
                    trend = Trend.DoubleDown,
                    subjectId = mayaAccount.subjectId,
                ),
            ),
            activeSubject = mayaAccount.toGlucoseSubject(),
            followerEnabled = true,
            alarmRule = defaultRule,
            nowMillis = now,
            accounts = listOf(mayaAccount),
            snoozedAlarmsBySubjectId = mapOf(
                mayaAccount.subjectId to AlarmState.Snoozed(
                    until = now - 1_000L,
                    previousReason = AlarmReason.URGENT_LOW,
                ),
            ),
        )

        assertNotNull(clause)
        assertEquals(mayaAccount.subjectId, clause!!.subjectId)
        assertEquals(GlucoseClauseTrigger.URGENT_LOW, clause.trigger)
    }
}
