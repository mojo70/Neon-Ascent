package com.neon.ascent.core.data.glucose

import com.neon.ascent.core.domain.glucose.GlucoseAccount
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class GlucoseRepositoryMultiAccountPollingTest {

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
            readings.map { it.values.maxByOrNull { r -> r.timestamp } }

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
                map.values.filter { it.subjectId == subjectId && it.timestamp >= timestamp }
                    .sortedByDescending { it.timestamp }
            }

        override suspend fun deleteOlderThan(timestamp: Long) {
            readings.value = readings.value.filterKeys { it.second >= timestamp }
        }

        override suspend fun deleteOlderThanForSubject(subjectId: String, timestamp: Long) {
            readings.value = readings.value.filterKeys { (subj, ts) -> subj != subjectId || ts >= timestamp }
        }

        override suspend fun getAllReadings(): List<GlucoseReadingEntity> = readings.value.values.toList()
        override suspend fun clearAllReadings() { readings.value = emptyMap() }

        override suspend fun upsertSubject(subject: GlucoseSubjectEntity) {
            subjects.value = subjects.value + (subject.id to subject)
        }

        override suspend fun upsertSubjects(subjects: List<GlucoseSubjectEntity>) {
            this.subjects.value = this.subjects.value + subjects.associateBy { it.id }
        }

        override fun observeSubjects(): Flow<List<GlucoseSubjectEntity>> =
            subjects.map { it.values.toList() }

        override suspend fun getAllSubjects(): List<GlucoseSubjectEntity> = subjects.value.values.toList()
        override suspend fun clearAllSubjects() { subjects.value = emptyMap() }
    }

    private class FakeGlucoseAccountDao : GlucoseAccountDao {
        private val accounts = MutableStateFlow<Map<String, GlucoseAccountEntity>>(emptyMap())

        override fun observeAll(): Flow<List<GlucoseAccountEntity>> =
            accounts.map { it.values.toList() }

        override suspend fun getAll(): List<GlucoseAccountEntity> = accounts.value.values.toList()
        override suspend fun getById(id: String): GlucoseAccountEntity? = accounts.value[id]
        override suspend fun getSelf(): GlucoseAccountEntity? =
            accounts.value.values.firstOrNull { it.subject == "SELF" }

        override suspend fun upsert(account: GlucoseAccountEntity) {
            accounts.value = accounts.value + (account.id to account)
        }

        override suspend fun upsertAll(accounts: List<GlucoseAccountEntity>) {
            this.accounts.value = this.accounts.value + accounts.associateBy { it.id }
        }

        override suspend fun deleteById(id: String) { accounts.value = accounts.value - id }
        override suspend fun clearAll() { accounts.value = emptyMap() }
    }

    private class ScriptedSource(
        private val block: suspend () -> Result<List<GlucoseReading>>,
    ) : GlucoseSource {
        val callCount = AtomicInteger(0)
        override suspend fun fetchLatest(): Result<List<GlucoseReading>> {
            callCount.incrementAndGet()
            return block()
        }
    }

    private fun buildFixture(
        now: Long,
        primarySources: Map<String, GlucoseSource>,
        fallbackSources: Map<String, GlucoseSource> = emptyMap(),
    ): Triple<GlucoseAccountRepositoryImpl, GlucoseRepositoryImpl, FakeGlucoseDao> {
        val glucoseDao = FakeGlucoseDao()
        val accountDao = FakeGlucoseAccountDao()
        val accountRepo = GlucoseAccountRepositoryImpl(
            accountDao = accountDao,
            glucoseDao = glucoseDao,
            credentialStore = InMemoryGlucoseAccountCredentialStore(),
            legacyDexcomCredentialStore = null,
            legacyNightscoutCredentialStore = null,
            legacySubjectStore = null,
            legacyAlarmPreferences = null,
            legacyNightscoutPreferences = null,
            migrationStateStore = InMemoryGlucoseAccountMigrationStateStore(initialMigrated = true),
            nowMillis = { now },
        )
        val glucoseRepo = GlucoseRepositoryImpl(
            primarySource = ScriptedSource { Result.success(emptyList()) },
            glucoseDao = glucoseDao,
            nowMillis = { now },
            accountRepository = accountRepo,
            accountPrimarySourceFactory = { account ->
                primarySources[account.id]
                    ?: ScriptedSource { Result.failure(IllegalStateException("No scripted primary for ${account.id}")) }
            },
            accountFallbackSourceFactory = { account -> fallbackSources[account.id] },
        )
        return Triple(accountRepo, glucoseRepo, glucoseDao)
    }

    @Test
    fun `failure on one account does not affect polling or persistence of other enabled accounts`() = runBlocking {
        val now = 1_700_000_000_000L
        val selfAcct = GlucoseAccount.self(id = "acct_self", enabled = true)
        val mayaAcct = GlucoseAccount.other(displayName = "Maya", id = "acct_maya", enabled = true)
        val alexAcct = GlucoseAccount.other(displayName = "Alex", id = "acct_alex", enabled = false)

        val selfSource = ScriptedSource {
            Result.failure(ShareApiException.AuthenticationException(message = "Bad credentials"))
        }
        val mayaSource = ScriptedSource {
            Result.success(listOf(GlucoseReading(value = 132, timestamp = now - 60_000L, trend = Trend.Flat)))
        }
        val alexSource = ScriptedSource {
            Result.success(listOf(GlucoseReading(value = 99, timestamp = now - 60_000L, trend = Trend.Up)))
        }

        val (accountRepo, glucoseRepo, _) = buildFixture(
            now = now,
            primarySources = mapOf(
                selfAcct.id to selfSource,
                mayaAcct.id to mayaSource,
                alexAcct.id to alexSource,
            ),
        )
        accountRepo.saveAccount(selfAcct).getOrThrow()
        accountRepo.saveAccount(mayaAcct).getOrThrow()
        accountRepo.saveAccount(alexAcct).getOrThrow()

        val results = glucoseRepo.refreshAllEnabledAccounts()

        // Disabled account was never polled
        assertEquals(0, alexSource.callCount.get())
        assertFalse(alexAcct.id in results)

        // Failing SELF account reports failure without disrupting Maya
        val selfResult = results[selfAcct.id] as GlucoseRefreshResult.RequestFailed
        assertEquals(GlucoseRefreshFailureReason.AUTHENTICATION_FAILED, selfResult.reason)
        assertNull(glucoseRepo.observeLatestForSubject(selfAcct.subjectId).first())

        // Maya succeeded and persisted strictly under Maya's subjectId
        val mayaResult = results[mayaAcct.id] as GlucoseRefreshResult.NewData
        assertEquals(132, mayaResult.latestReading.value)
        assertEquals(mayaAcct.subjectId, mayaResult.latestReading.subjectId)
        assertEquals(132, glucoseRepo.observeLatestForSubject(mayaAcct.subjectId).first()?.value)
        assertEquals(1, selfSource.callCount.get())
        assertEquals(1, mayaSource.callCount.get())
    }

    @Test
    fun `each account falls back only to its own Nightscout and preserves per-subject provenance`() = runBlocking {
        val now = 1_700_000_000_000L
        val sharedTimestamp = now - 60_000L
        val staleTimestamp = now - 25 * 60_000L

        // SELF: Share is stale (25m old) -> should fall back to SELF's Nightscout (returns reading at sharedTimestamp)
        val selfAcct = GlucoseAccount.self(
            id = "acct_self",
            enabled = true,
            nightscout = NightscoutFallbackSettings(
                enabled = true,
                baseUrl = "https://self.ns.example.com",
                staleThresholdMinutes = 15,
            ),
        )
        // Maya: Share is fresh at the EXACT same timestamp -> should NOT touch Nightscout, provenance stays SHARE
        val mayaAcct = GlucoseAccount.other(
            displayName = "Maya",
            id = "acct_maya",
            enabled = true,
            nightscout = NightscoutFallbackSettings(
                enabled = true,
                baseUrl = "https://maya.ns.example.com",
                staleThresholdMinutes = 15,
            ),
        )
        // Sam: Share fails and Nightscout is disabled -> fails without calling any Nightscout
        val samAcct = GlucoseAccount.other(
            displayName = "Sam",
            id = "acct_sam",
            enabled = true,
            nightscout = NightscoutFallbackSettings(enabled = false, baseUrl = ""),
        )
        // Elena: Share fails, Elena's Nightscout returns 401 -> records UNAUTHORIZED only on Elena
        val elenaAcct = GlucoseAccount.other(
            displayName = "Elena",
            id = "acct_elena",
            enabled = true,
            nightscout = NightscoutFallbackSettings(
                enabled = true,
                baseUrl = "https://elena.ns.example.com",
                staleThresholdMinutes = 15,
            ),
        )

        val selfPrimary = ScriptedSource {
            Result.success(listOf(GlucoseReading(value = 110, timestamp = staleTimestamp, trend = Trend.Flat)))
        }
        val selfFallback = ScriptedSource {
            Result.success(listOf(GlucoseReading(value = 148, timestamp = sharedTimestamp, trend = Trend.Up)))
        }
        val mayaPrimary = ScriptedSource {
            Result.success(listOf(GlucoseReading(value = 95, timestamp = sharedTimestamp, trend = Trend.Flat)))
        }
        val mayaFallback = ScriptedSource {
            Result.success(listOf(GlucoseReading(value = 250, timestamp = now, trend = Trend.DoubleUp)))
        }
        val samPrimary = ScriptedSource {
            Result.failure(ShareApiException.NetworkException("Offline", isTimeout = false))
        }
        val elenaPrimary = ScriptedSource {
            Result.failure(ShareApiException.NetworkException("Timeout", isTimeout = true))
        }
        val elenaFallback = ScriptedSource {
            Result.failure(NightscoutApiException.AuthenticationException(httpCode = 401, message = "Unauthorized"))
        }

        val (accountRepo, glucoseRepo, _) = buildFixture(
            now = now,
            primarySources = mapOf(
                selfAcct.id to selfPrimary,
                mayaAcct.id to mayaPrimary,
                samAcct.id to samPrimary,
                elenaAcct.id to elenaPrimary,
            ),
            fallbackSources = mapOf(
                selfAcct.id to selfFallback,
                mayaAcct.id to mayaFallback,
                elenaAcct.id to elenaFallback,
            ),
        )
        accountRepo.saveAccount(selfAcct).getOrThrow()
        accountRepo.saveAccount(mayaAcct).getOrThrow()
        accountRepo.saveAccount(samAcct).getOrThrow()
        accountRepo.saveAccount(elenaAcct).getOrThrow()

        val results = glucoseRepo.refreshAllEnabledAccounts()

        // SELF fell back to its own Nightscout
        assertEquals(1, selfFallback.callCount.get())
        val selfResult = results[selfAcct.id] as GlucoseRefreshResult.NewData
        assertEquals(GlucoseDataSource.NIGHTSCOUT, selfResult.source)
        val selfLatest = glucoseRepo.observeLatestForSubject(selfAcct.subjectId).first()!!
        assertEquals(148, selfLatest.value)
        assertEquals(GlucoseDataSource.NIGHTSCOUT, selfLatest.source)

        // Maya stayed on Share even though timestamp == SELF's Nightscout timestamp
        assertEquals(0, mayaFallback.callCount.get())
        val mayaResult = results[mayaAcct.id] as GlucoseRefreshResult.NewData
        assertEquals(GlucoseDataSource.SHARE, mayaResult.source)
        val mayaLatest = glucoseRepo.observeLatestForSubject(mayaAcct.subjectId).first()!!
        assertEquals(95, mayaLatest.value)
        assertEquals(GlucoseDataSource.SHARE, mayaLatest.source)

        // Sam failed with network error and had no Nightscout fallback attempt
        assertTrue(results[samAcct.id] is GlucoseRefreshResult.RequestFailed)
        assertEquals(
            NightscoutFallbackStatus.Idle,
            glucoseRepo.accountPollStates.value[samAcct.id]?.fallbackStatus,
        )

        // Elena recorded UNAUTHORIZED strictly on Elena's AccountPollState
        assertEquals(1, elenaFallback.callCount.get())
        val elenaNsStatus = glucoseRepo.accountPollStates.value[elenaAcct.id]?.fallbackStatus
            as NightscoutFallbackStatus.Failed
        assertEquals(NightscoutFallbackFailureReason.UNAUTHORIZED, elenaNsStatus.reason)
        assertTrue(glucoseRepo.accountPollStates.value[selfAcct.id]?.fallbackStatus is NightscoutFallbackStatus.Succeeded)
    }

    @Test
    fun `unexpected runtime exception on one account does not cancel sibling accounts`() = runBlocking {
        val now = 1_700_000_000_000L
        val crashingAcct = GlucoseAccount.self(id = "acct_crash", enabled = true)
        val healthyAcct = GlucoseAccount.other(displayName = "Jordan", id = "acct_jordan", enabled = true)

        val (accountRepo, glucoseRepo, _) = buildFixture(
            now = now,
            primarySources = mapOf(
                crashingAcct.id to ScriptedSource { throw RuntimeException("Boom") },
                healthyAcct.id to ScriptedSource {
                    Result.success(listOf(GlucoseReading(value = 112, timestamp = now - 30_000L, trend = Trend.Flat)))
                },
            ),
        )
        accountRepo.saveAccount(crashingAcct).getOrThrow()
        accountRepo.saveAccount(healthyAcct).getOrThrow()

        val results = glucoseRepo.refreshAllEnabledAccounts()

        assertTrue(results[crashingAcct.id] is GlucoseRefreshResult.RequestFailed)
        val healthyResult = results[healthyAcct.id] as GlucoseRefreshResult.NewData
        assertEquals(112, healthyResult.latestReading.value)
        assertEquals(112, glucoseRepo.observeLatestForSubject(healthyAcct.subjectId).first()?.value)
    }
}
