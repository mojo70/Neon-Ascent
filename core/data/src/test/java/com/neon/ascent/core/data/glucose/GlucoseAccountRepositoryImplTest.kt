package com.neon.ascent.core.data.glucose

import com.neon.ascent.core.domain.alarm.AlarmRule
import com.neon.ascent.core.domain.glucose.GlucoseAccount
import com.neon.ascent.core.domain.glucose.GlucoseAccountValidationException
import com.neon.ascent.core.domain.glucose.GlucoseAlarmPreferences
import com.neon.ascent.core.domain.glucose.GlucoseSubject
import com.neon.ascent.core.domain.glucose.GlucoseSubjectType
import com.neon.ascent.core.domain.glucose.NightscoutFallbackPreferences
import com.neon.ascent.core.domain.glucose.NightscoutFallbackSettings
import com.neon.ascent.core.domain.glucose.ShareCredentials
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GlucoseAccountRepositoryImplTest {

    private class FakeGlucoseAccountDao : GlucoseAccountDao {
        private val accounts = MutableStateFlow<Map<String, GlucoseAccountEntity>>(emptyMap())

        override fun observeAll(): Flow<List<GlucoseAccountEntity>> =
            accounts.map { map -> map.values.toList() }

        override suspend fun getAll(): List<GlucoseAccountEntity> = accounts.value.values.toList()

        override suspend fun getById(id: String): GlucoseAccountEntity? = accounts.value[id]

        override suspend fun getSelf(): GlucoseAccountEntity? =
            accounts.value.values.firstOrNull { it.subject == GlucoseSubjectType.SELF.name }

        override suspend fun upsert(account: GlucoseAccountEntity) {
            accounts.value = accounts.value + (account.id to account)
        }

        override suspend fun upsertAll(accounts: List<GlucoseAccountEntity>) {
            this.accounts.value = this.accounts.value + accounts.associateBy { it.id }
        }

        override suspend fun deleteById(id: String) {
            accounts.value = accounts.value - id
        }

        override suspend fun clearAll() {
            accounts.value = emptyMap()
        }
    }

    private class FakeGlucoseDao : GlucoseDao {
        private val readings = MutableStateFlow<Map<Pair<String, Long>, GlucoseReadingEntity>>(emptyMap())
        val subjects = MutableStateFlow<Map<String, GlucoseSubjectEntity>>(emptyMap())

        override suspend fun insert(reading: GlucoseReadingEntity) {
            readings.value = readings.value + ((reading.subjectId to reading.timestamp) to reading)
        }

        override suspend fun insertAll(readings: List<GlucoseReadingEntity>) {
            this.readings.value = this.readings.value + readings.associateBy { it.subjectId to it.timestamp }
        }

        override fun getLatest(): Flow<GlucoseReadingEntity?> =
            readings.map { it.values.maxByOrNull { r -> r.timestamp } }

        override fun getLatestForSubject(subjectId: String): Flow<GlucoseReadingEntity?> =
            readings.map { map -> map.values.filter { it.subjectId == subjectId }.maxByOrNull { it.timestamp } }

        override fun getSince(timestamp: Long): Flow<List<GlucoseReadingEntity>> =
            readings.map { map -> map.values.filter { it.timestamp >= timestamp } }

        override fun getSinceForSubject(subjectId: String, timestamp: Long): Flow<List<GlucoseReadingEntity>> =
            readings.map { map -> map.values.filter { it.subjectId == subjectId && it.timestamp >= timestamp } }

        override suspend fun deleteOlderThan(timestamp: Long) {}
        override suspend fun deleteOlderThanForSubject(subjectId: String, timestamp: Long) {}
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

        override suspend fun clearAllSubjects() {
            subjects.value = emptyMap()
        }
    }

    private class FakeLegacyDexcomStore : DexcomCredentialStore {
        private var user: String? = null
        private var pass: String? = null
        private var accId: String? = null
        private var sessId: String? = null

        override fun save(username: String, password: String) {
            user = username.trim()
            pass = password
            accId = null
            sessId = null
        }

        override fun getUsername(): String? = user
        override fun getPassword(): String? = pass
        override fun clear() { user = null; pass = null; accId = null; sessId = null }
        override fun getAccountId(): String? = accId
        override fun saveAccountId(accountId: String) { accId = accountId }
        override fun getSessionId(): String? = sessId
        override fun saveSessionId(sessionId: String) { sessId = sessionId }
        override fun clearSession() { sessId = null }
    }

    private class FakeLegacyNightscoutStore : NightscoutCredentialStore {
        private var secret: String? = null
        override fun saveApiSecret(secret: String) { this.secret = secret.trim().ifBlank { null } }
        override fun getApiSecret(): String? = secret
        override fun clear() { secret = null }
    }

    private class FakeAlarmPreferences(initial: AlarmRule = AlarmRule()) : GlucoseAlarmPreferences {
        private val ruleFlow = MutableStateFlow(initial)
        private val snoozeFlow = MutableStateFlow(15)
        override val alarmRule: Flow<AlarmRule> = ruleFlow
        override val snoozeMinutes: Flow<Int> = snoozeFlow
        override suspend fun setAlarmRule(rule: AlarmRule) { ruleFlow.value = rule }
        override suspend fun setSnoozeMinutes(minutes: Int) { snoozeFlow.value = minutes }
    }

    private class FakeNightscoutPreferences(
        initial: NightscoutFallbackSettings = NightscoutFallbackSettings(),
        reentryPending: Boolean = false,
    ) : NightscoutFallbackPreferences {
        private val settingsFlow = MutableStateFlow(initial)
        private val reentryFlow = MutableStateFlow(reentryPending)
        override val nightscoutSettings: Flow<NightscoutFallbackSettings> = settingsFlow
        override val nightscoutTokenReentryPending: Flow<Boolean> = reentryFlow
        override suspend fun setNightscoutSettings(settings: NightscoutFallbackSettings) {
            settingsFlow.value = settings
        }
        override suspend fun setNightscoutTokenReentryPending(pending: Boolean) {
            reentryFlow.value = pending
        }
    }

    private fun createFixture(
        legacyDexcom: FakeLegacyDexcomStore = FakeLegacyDexcomStore(),
        legacyNightscout: FakeLegacyNightscoutStore = FakeLegacyNightscoutStore(),
        legacySubject: GlucoseSubject = GlucoseSubject.self(),
        legacyAlarmRule: AlarmRule = AlarmRule(),
        legacyNightscoutSettings: NightscoutFallbackSettings = NightscoutFallbackSettings(),
        legacyNightscoutReentry: Boolean = false,
    ): Fixture {
        val accountDao = FakeGlucoseAccountDao()
        val glucoseDao = FakeGlucoseDao()
        val credentialStore = InMemoryGlucoseAccountCredentialStore()
        val migrationStore = InMemoryGlucoseAccountMigrationStateStore()
        val repo = GlucoseAccountRepositoryImpl(
            accountDao = accountDao,
            glucoseDao = glucoseDao,
            credentialStore = credentialStore,
            legacyDexcomCredentialStore = legacyDexcom,
            legacyNightscoutCredentialStore = legacyNightscout,
            legacySubjectStore = InMemoryGlucoseSubjectStore(legacySubject),
            legacyAlarmPreferences = FakeAlarmPreferences(legacyAlarmRule),
            legacyNightscoutPreferences = FakeNightscoutPreferences(
                initial = legacyNightscoutSettings,
                reentryPending = legacyNightscoutReentry,
            ),
            migrationStateStore = migrationStore,
            nowMillis = { 10_000L },
        )
        return Fixture(repo, accountDao, glucoseDao, credentialStore, migrationStore)
    }

    private data class Fixture(
        val repo: GlucoseAccountRepositoryImpl,
        val accountDao: FakeGlucoseAccountDao,
        val glucoseDao: FakeGlucoseDao,
        val credentialStore: InMemoryGlucoseAccountCredentialStore,
        val migrationStore: InMemoryGlucoseAccountMigrationStateStore,
    )

    @Test
    fun `persists SELF and multiple OTHER accounts with independent thresholds and nightscout`() = runBlocking {
        val f = createFixture()

        val selfThresholds = AlarmRule(highThreshold = 190, lowThreshold = 75, urgentLowThreshold = 55)
        val selfNightscout = NightscoutFallbackSettings(enabled = true, baseUrl = "https://self-ns.example.com", staleThresholdMinutes = 15)
        val selfSaved = f.repo.saveAccount(
            account = GlucoseAccount.self(id = "acct_self", thresholds = selfThresholds, nightscout = selfNightscout),
            shareCredentials = ShareCredentials("self@example.com", "self-pass"),
            nightscoutSecret = "self-token",
        ).getOrThrow()

        val mayaThresholds = AlarmRule(highThreshold = 220, lowThreshold = 80, urgentLowThreshold = 60)
        val mayaNightscout = NightscoutFallbackSettings(enabled = true, baseUrl = "https://maya-ns.example.com", staleThresholdMinutes = 20)
        val mayaSaved = f.repo.saveAccount(
            account = GlucoseAccount.other(displayName = "Maya", id = "acct_maya", thresholds = mayaThresholds, nightscout = mayaNightscout),
            shareCredentials = ShareCredentials("maya@example.com", "maya-pass"),
            nightscoutSecret = "maya-token",
        ).getOrThrow()

        val alexSaved = f.repo.saveAccount(
            account = GlucoseAccount.other(displayName = "Alex", id = "acct_alex", enabled = false),
            shareCredentials = ShareCredentials("alex@example.com", "alex-pass"),
        ).getOrThrow()

        val all = f.repo.observeAccounts().first()
        assertEquals(listOf(selfSaved, alexSaved, mayaSaved), all)

        val enabledOnly = f.repo.observeEnabledAccounts().first()
        assertEquals(listOf(selfSaved, mayaSaved), enabledOnly)

        assertEquals(selfThresholds, f.repo.getAccount("acct_self")?.thresholds)
        assertEquals(mayaThresholds, f.repo.getAccount("acct_maya")?.thresholds)
        assertEquals("https://self-ns.example.com", f.repo.getAccount("acct_self")?.nightscout?.baseUrl)
        assertEquals("https://maya-ns.example.com", f.repo.getAccount("acct_maya")?.nightscout?.baseUrl)
        assertFalse(f.repo.getAccount("acct_alex")!!.nightscout.isConfigured)

        // Credentials remain strictly isolated per account
        assertEquals("self@example.com", f.credentialStore.getShareUsername("acct_self"))
        assertEquals("self-pass", f.credentialStore.getSharePassword("acct_self"))
        assertEquals("self-token", f.credentialStore.getNightscoutSecret("acct_self"))

        assertEquals("maya@example.com", f.credentialStore.getShareUsername("acct_maya"))
        assertEquals("maya-pass", f.credentialStore.getSharePassword("acct_maya"))
        assertEquals("maya-token", f.credentialStore.getNightscoutSecret("acct_maya"))

        assertEquals("alex@example.com", f.credentialStore.getShareUsername("acct_alex"))
        assertNull(f.credentialStore.getNightscoutSecret("acct_alex"))

        // Subject table stays synchronized for Codex/subject selectors
        val subjectIds = f.glucoseDao.getAllSubjects().map { it.id }.toSet()
        assertEquals(setOf("self", "other_maya", "other_alex"), subjectIds)
    }

    @Test
    fun `enforces at most one SELF account while permitting updates to existing SELF`() = runBlocking {
        val f = createFixture()

        val firstSelf = f.repo.saveAccount(GlucoseAccount.self(id = "self_1")).getOrThrow()
        assertEquals("self_1", f.repo.getSelfAccount()?.id)

        // Second SELF with a different id is rejected
        val secondAttempt = f.repo.saveAccount(GlucoseAccount.self(id = "self_2"))
        assertTrue(secondAttempt.isFailure)
        val err = secondAttempt.exceptionOrNull()
        assertTrue(err is GlucoseAccountValidationException.DuplicateSelfAccount)
        assertEquals("self_1", (err as GlucoseAccountValidationException.DuplicateSelfAccount).existingAccountId)

        // Updating the existing SELF account (same id) succeeds
        val updatedSelf = f.repo.saveAccount(
            firstSelf.copy(thresholds = AlarmRule(highThreshold = 210, lowThreshold = 75, urgentLowThreshold = 55))
        ).getOrThrow()
        assertEquals(210, updatedSelf.thresholds.highThreshold)
        assertEquals(1, f.repo.getAccounts().size)

        // Promoting an OTHER account to SELF fails while self_1 exists
        val other = f.repo.saveAccount(GlucoseAccount.other(displayName = "Sam", id = "acct_sam")).getOrThrow()
        val promoteFail = f.repo.saveAccount(
            GlucoseAccount.self(id = other.id)
        )
        assertTrue(promoteFail.isFailure)
        assertTrue(promoteFail.exceptionOrNull() is GlucoseAccountValidationException.DuplicateSelfAccount)

        // Deleting self_1 allows promoting Sam to SELF
        f.repo.deleteAccount("self_1")
        val promoted = f.repo.saveAccount(GlucoseAccount.self(id = other.id)).getOrThrow()
        assertTrue(promoted.isSelf)
        assertEquals(GlucoseSubject.SELF_SUBJECT_ID, promoted.subjectId)
    }

    @Test
    fun `assigns distinct subjectIds when two OTHER accounts share displayName`() = runBlocking {
        val f = createFixture()

        val alex1 = f.repo.saveAccount(GlucoseAccount.other(displayName = "Alex", id = "acct_1")).getOrThrow()
        val alex2 = f.repo.saveAccount(GlucoseAccount.other(displayName = "Alex", id = "acct_2")).getOrThrow()

        assertEquals("other_alex", alex1.subjectId)
        assertEquals("other_alex_2", alex2.subjectId)
        assertNotEquals(alex1.subjectId, alex2.subjectId)
    }

    @Test
    fun `enforces max accounts cap on insert while allowing edits at capacity`() = runBlocking {
        val f = createFixture()

        f.repo.saveAccount(GlucoseAccount.self(id = "acct_0")).getOrThrow()
        for (i in 1 until GlucoseAccount.MAX_ACCOUNTS) {
            f.repo.saveAccount(GlucoseAccount.other(displayName = "Person $i", id = "acct_$i")).getOrThrow()
        }
        assertEquals(GlucoseAccount.MAX_ACCOUNTS, f.repo.getAccounts().size)

        val overflow = f.repo.saveAccount(GlucoseAccount.other(displayName = "Extra", id = "acct_extra"))
        assertTrue(overflow.isFailure)
        assertTrue(overflow.exceptionOrNull() is GlucoseAccountValidationException.MaxAccountsReached)

        // Editing an existing account still succeeds at capacity
        val existing = f.repo.getAccount("acct_1")!!
        val edited = f.repo.saveAccount(existing.copy(enabled = false)).getOrThrow()
        assertFalse(edited.enabled)
    }

    @Test
    fun `deleteAccount wipes encrypted credentials for deleted account only`() = runBlocking {
        val f = createFixture()

        f.repo.saveAccount(
            GlucoseAccount.other(displayName = "A", id = "acct_1"),
            shareCredentials = ShareCredentials("user1", "pass1"),
            nightscoutSecret = "ns1",
        ).getOrThrow()
        f.repo.saveAccount(
            GlucoseAccount.other(displayName = "B", id = "acct_1_b"),
            shareCredentials = ShareCredentials("user2", "pass2"),
            nightscoutSecret = "ns2",
        ).getOrThrow()

        f.repo.deleteAccount("acct_1")

        assertNull(f.repo.getAccount("acct_1"))
        assertFalse(f.credentialStore.hasShareCredentials("acct_1"))
        assertFalse(f.credentialStore.hasNightscoutSecret("acct_1"))

        // Prefix-similar account ID remains untouched
        assertNotNull(f.repo.getAccount("acct_1_b"))
        assertEquals("user2", f.credentialStore.getShareUsername("acct_1_b"))
        assertEquals("pass2", f.credentialStore.getSharePassword("acct_1_b"))
        assertEquals("ns2", f.credentialStore.getNightscoutSecret("acct_1_b"))
    }

    @Test
    fun `scoped dexcom and nightscout adapters isolate sessions and secrets per account`() {
        val store = InMemoryGlucoseAccountCredentialStore()
        val dexcomA = store.dexcomStoreForAccount("acct_a")
        val dexcomB = store.dexcomStoreForAccount("acct_b")
        val nsA = store.nightscoutStoreForAccount("acct_a")
        val nsB = store.nightscoutStoreForAccount("acct_b")

        dexcomA.save("alice", "alice-pw")
        dexcomA.saveAccountId("dex-a")
        dexcomA.saveSessionId("sess-a")
        nsA.saveApiSecret("ns-secret-a")

        dexcomB.save("bob", "bob-pw")
        dexcomB.saveAccountId("dex-b")
        dexcomB.saveSessionId("sess-b")
        nsB.saveApiSecret("ns-secret-b")

        dexcomA.clearSession()
        assertNull(dexcomA.getSessionId())
        assertEquals("dex-a", dexcomA.getAccountId())
        assertEquals("sess-b", dexcomB.getSessionId())

        dexcomA.clear()
        assertFalse(dexcomA.hasCredentials())
        assertTrue(dexcomB.hasCredentials())
        assertEquals("ns-secret-a", nsA.getApiSecret())
        assertEquals("ns-secret-b", nsB.getApiSecret())
    }

    @Test
    fun `setAccountEnabled updates state and returns AccountNotFound for unknown id`() = runBlocking {
        val f = createFixture()
        f.repo.saveAccount(GlucoseAccount.self(id = "self_1", enabled = true)).getOrThrow()

        val disabled = f.repo.setAccountEnabled("self_1", false).getOrThrow()
        assertFalse(disabled.enabled)
        assertFalse(f.repo.getAccount("self_1")!!.enabled)

        val missing = f.repo.setAccountEnabled("does_not_exist", true)
        assertTrue(missing.isFailure)
        assertTrue(missing.exceptionOrNull() is GlucoseAccountValidationException.AccountNotFound)
    }

    @Test
    fun `replaceAllAccounts validates at-most-one SELF and cleans up removed account credentials`() = runBlocking {
        val f = createFixture()

        f.repo.saveAccount(
            GlucoseAccount.self(id = "old_self"),
            shareCredentials = ShareCredentials("old", "old-pw"),
            nightscoutSecret = "old-ns",
        ).getOrThrow()

        // Rejects two SELF accounts
        val invalid = f.repo.replaceAllAccounts(
            listOf(GlucoseAccount.self(id = "s1"), GlucoseAccount.self(id = "s2"))
        )
        assertTrue(invalid.isFailure)
        assertTrue(invalid.exceptionOrNull() is GlucoseAccountValidationException.DuplicateSelfAccount)
        // Original state preserved
        assertNotNull(f.repo.getAccount("old_self"))

        // Valid replace clears removed account's credentials
        val restored = f.repo.replaceAllAccounts(
            listOf(
                GlucoseAccount.other(displayName = "Child", id = "new_child", shareCredentialsReentryPending = true),
            )
        ).getOrThrow()

        assertEquals(1, restored.size)
        assertEquals("new_child", restored.single().id)
        assertNull(f.repo.getAccount("old_self"))
        assertFalse(f.credentialStore.hasShareCredentials("old_self"))
        assertFalse(f.credentialStore.hasNightscoutSecret("old_self"))
    }

    @Test
    fun `ensureMigratedFromLegacySingleAccount migrates once and never resurrects deleted account`() = runBlocking {
        val legacyDexcom = FakeLegacyDexcomStore().apply {
            save("legacy-user", "legacy-pass")
            saveAccountId("legacy-dex-id")
            saveSessionId("legacy-session")
        }
        val legacyNs = FakeLegacyNightscoutStore().apply {
            saveApiSecret("legacy-ns-token")
        }
        val f = createFixture(
            legacyDexcom = legacyDexcom,
            legacyNightscout = legacyNs,
            legacySubject = GlucoseSubject.other("Jordan", id = "other_jordan"),
            legacyAlarmRule = AlarmRule(highThreshold = 195, lowThreshold = 72, urgentLowThreshold = 58),
            legacyNightscoutSettings = NightscoutFallbackSettings(
                enabled = true,
                baseUrl = "https://jordan-ns.example.com",
                staleThresholdMinutes = 12,
            ),
        )

        val migrated = f.repo.ensureMigratedFromLegacySingleAccount()
        assertNotNull(migrated)
        assertEquals(GlucoseSubjectType.OTHER, migrated!!.subject)
        assertEquals("Jordan", migrated.resolvedDisplayName)
        assertEquals("other_jordan", migrated.subjectId)
        assertEquals(195, migrated.thresholds.highThreshold)
        assertEquals("https://jordan-ns.example.com", migrated.nightscout.baseUrl)
        assertEquals("legacy-user", f.credentialStore.getShareUsername(migrated.id))
        assertEquals("legacy-pass", f.credentialStore.getSharePassword(migrated.id))
        assertEquals("legacy-dex-id", f.credentialStore.getShareAccountId(migrated.id))
        assertEquals("legacy-session", f.credentialStore.getShareSessionId(migrated.id))
        assertEquals("legacy-ns-token", f.credentialStore.getNightscoutSecret(migrated.id))

        // Running migration again is a no-op
        assertNull(f.repo.ensureMigratedFromLegacySingleAccount())

        // Deleting the migrated account does not resurrect it on next migration call
        f.repo.deleteAccount(migrated.id)
        assertTrue(f.repo.getAccounts().isEmpty())
        assertNull(f.repo.ensureMigratedFromLegacySingleAccount())
        assertTrue(f.repo.getAccounts().isEmpty())
    }

    @Test
    fun `entity round-trip preserves non-secret metadata without storing credentials`() {
        val original = GlucoseAccount.other(
            displayName = "Elena",
            id = "acct_elena",
            subjectId = "other_elena",
            enabled = false,
            thresholds = AlarmRule(
                highThreshold = 205,
                lowThreshold = 75,
                urgentLowThreshold = 58,
                noDataTimeoutMinutes = 25,
                enabled = true,
            ),
            nightscout = NightscoutFallbackSettings(
                enabled = true,
                baseUrl = "https://elena.ns.example.com",
                staleThresholdMinutes = 18,
            ),
            shareCredentialsReentryPending = true,
            nightscoutTokenReentryPending = true,
            createdAt = 123_456L,
        )

        val roundTripped = original.toEntity().toDomain()
        assertEquals(original, roundTripped)
    }
}
