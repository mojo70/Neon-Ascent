package com.neon.ascent.feature.glucose.ui

import com.neon.ascent.core.data.glucose.DexcomCredentialStore
import com.neon.ascent.core.data.glucose.InMemoryGlucoseAccountCredentialStore
import com.neon.ascent.core.data.glucose.NightscoutApiException
import com.neon.ascent.core.data.glucose.NightscoutConfig
import com.neon.ascent.core.data.glucose.NightscoutCredentialStore
import com.neon.ascent.core.domain.alarm.AlarmReason
import com.neon.ascent.core.domain.alarm.AlarmRule
import com.neon.ascent.core.domain.alarm.AlarmState
import com.neon.ascent.core.domain.glucose.AccountPollState
import com.neon.ascent.core.domain.glucose.GlucoseAccount
import com.neon.ascent.core.domain.glucose.GlucoseAccountCredentialStatus
import com.neon.ascent.core.domain.glucose.GlucoseAccountRepository
import com.neon.ascent.core.domain.glucose.GlucoseAccountValidationException
import com.neon.ascent.core.domain.glucose.GlucoseAlarmPreferences
import com.neon.ascent.core.domain.glucose.GlucoseAlarmSnoozeStore
import com.neon.ascent.core.domain.glucose.GlucoseDataSource
import com.neon.ascent.core.domain.glucose.GlucoseFollowerController
import com.neon.ascent.core.domain.glucose.GlucoseReading
import com.neon.ascent.core.domain.glucose.GlucoseRefreshFailureReason
import com.neon.ascent.core.domain.glucose.GlucoseRefreshResult
import com.neon.ascent.core.domain.glucose.GlucoseRepository
import com.neon.ascent.core.domain.glucose.GlucoseSubject
import com.neon.ascent.core.domain.glucose.GlucoseSubjectType
import com.neon.ascent.core.domain.glucose.NightscoutFallbackPreferences
import com.neon.ascent.core.domain.glucose.NightscoutFallbackSettings
import com.neon.ascent.core.domain.glucose.NightscoutFallbackStatus
import com.neon.ascent.core.domain.glucose.ShareCredentials
import com.neon.ascent.core.domain.glucose.Trend
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class GlucoseViewModelAccountsTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun addSelfAndOtherAccounts_populatesUiStateWithCredentialsThresholdsAndNightscout() =
        runTest(testDispatcher) {
            val credStore = InMemoryGlucoseAccountCredentialStore()
            val accountRepo = FakeGlucoseAccountRepository(credStore)
            val glucoseRepo = FakeMultiAccountGlucoseRepository()
            val vm = createViewModel(
                glucoseRepo = glucoseRepo,
                accountRepo = accountRepo,
                accountCredStore = credStore,
            )
            val job = startCollecting(vm)
            advanceUntilIdle()

            var selfSaved = false
            vm.saveGlucoseAccount(
                accountId = null,
                subject = GlucoseSubjectType.SELF,
                displayName = null,
                enabled = true,
                shareUsername = "self@example.com",
                sharePassword = "self-password-123",
                thresholds = AlarmRule(
                    highThreshold = 200,
                    lowThreshold = 75,
                    urgentLowThreshold = 58,
                    noDataTimeoutMinutes = 25,
                    enabled = true,
                ),
                nightscoutSettings = NightscoutFallbackSettings(
                    enabled = true,
                    baseUrl = "https://self-ns.example.com",
                    staleThresholdMinutes = 15,
                ),
                nightscoutSecret = "self-ns-token",
                onSuccess = { selfSaved = true },
            )
            advanceUntilIdle()
            assertTrue(selfSaved)

            var otherSaved = false
            vm.saveGlucoseAccount(
                accountId = null,
                subject = GlucoseSubjectType.OTHER,
                displayName = "Maya",
                enabled = true,
                shareUsername = "maya@example.com",
                sharePassword = "maya-password-456",
                thresholds = AlarmRule(
                    highThreshold = 240,
                    lowThreshold = 80,
                    urgentLowThreshold = 60,
                    noDataTimeoutMinutes = 20,
                    enabled = true,
                ),
                nightscoutSettings = NightscoutFallbackSettings(),
                nightscoutSecret = null,
                onSuccess = { otherSaved = true },
            )
            advanceUntilIdle()
            assertTrue(otherSaved)

            val accounts = vm.uiState.value.accounts
            assertEquals(2, accounts.size)

            // SELF account is ordered first with distinct badge metadata
            val selfItem = accounts[0]
            assertTrue(selfItem.account.isSelf)
            assertEquals("You", selfItem.account.resolvedDisplayName)
            assertTrue(selfItem.hasShareCredentials)
            assertEquals("self@example.com", selfItem.shareUsername)
            assertTrue(selfItem.hasNightscoutSecret)
            assertEquals(200, selfItem.account.thresholds.highThreshold)
            assertEquals("https://self-ns.example.com", selfItem.account.nightscout.baseUrl)
            assertEquals("self-password-123", credStore.getSharePassword(selfItem.account.id))
            assertEquals("self-ns-token", credStore.getNightscoutSecret(selfItem.account.id))

            // OTHER account has its own independent credentials and thresholds
            val mayaItem = accounts[1]
            assertFalse(mayaItem.account.isSelf)
            assertEquals("Maya", mayaItem.account.resolvedDisplayName)
            assertTrue(mayaItem.hasShareCredentials)
            assertFalse(mayaItem.hasNightscoutSecret)
            assertEquals(240, mayaItem.account.thresholds.highThreshold)
            assertEquals("maya-password-456", credStore.getSharePassword(mayaItem.account.id))
            assertTrue(glucoseRepo.refreshedAccountIds.containsAll(listOf(selfItem.account.id, mayaItem.account.id)))

            job.cancel()
        }

    @Test
    fun saveGlucoseAccount_enforcesSingleSelfAndNonBlankOtherName() =
        runTest(testDispatcher) {
            val credStore = InMemoryGlucoseAccountCredentialStore()
            val accountRepo = FakeGlucoseAccountRepository(credStore)
            val vm = createViewModel(accountRepo = accountRepo, accountCredStore = credStore)
            val job = startCollecting(vm)
            advanceUntilIdle()

            // Blank OTHER name rejected before persisting
            vm.saveGlucoseAccount(
                accountId = null,
                subject = GlucoseSubjectType.OTHER,
                displayName = "   ",
                enabled = true,
                shareUsername = null,
                sharePassword = null,
                thresholds = AlarmRule(),
                nightscoutSettings = NightscoutFallbackSettings(),
                nightscoutSecret = null,
            )
            advanceUntilIdle()
            assertNotNull(vm.uiState.value.accountMutationError)
            assertTrue(vm.uiState.value.accounts.isEmpty())

            vm.dismissAccountMutationError()
            advanceUntilIdle()
            assertNull(vm.uiState.value.accountMutationError)

            // Create first SELF account
            vm.saveGlucoseAccount(
                accountId = null,
                subject = GlucoseSubjectType.SELF,
                displayName = null,
                enabled = true,
                shareUsername = null,
                sharePassword = null,
                thresholds = AlarmRule(),
                nightscoutSettings = NightscoutFallbackSettings(),
                nightscoutSecret = null,
            )
            advanceUntilIdle()
            assertEquals(1, vm.uiState.value.accounts.size)

            // Second SELF account rejected by repository rule
            var secondSelfSucceeded = false
            accountRepo.forceDuplicateSelfOnNewSave = true
            vm.saveGlucoseAccount(
                accountId = null,
                subject = GlucoseSubjectType.SELF,
                displayName = null,
                enabled = true,
                shareUsername = null,
                sharePassword = null,
                thresholds = AlarmRule(),
                nightscoutSettings = NightscoutFallbackSettings(),
                nightscoutSecret = null,
                onSuccess = { secondSelfSucceeded = true },
            )
            advanceUntilIdle()
            assertFalse(secondSelfSucceeded)
            assertTrue(
                vm.uiState.value.accountMutationError.orEmpty().contains("SELF", ignoreCase = true),
            )

            job.cancel()
        }

    @Test
    fun editAccount_preservesSavedCredentialsWhenBlank_andSupportsExplicitClearAndToggle() =
        runTest(testDispatcher) {
            val credStore = InMemoryGlucoseAccountCredentialStore()
            val accountRepo = FakeGlucoseAccountRepository(credStore)
            val vm = createViewModel(accountRepo = accountRepo, accountCredStore = credStore)
            val job = startCollecting(vm)
            advanceUntilIdle()

            vm.saveGlucoseAccount(
                accountId = null,
                subject = GlucoseSubjectType.OTHER,
                displayName = "Alex",
                enabled = true,
                shareUsername = "alex@example.com",
                sharePassword = "alex-secret-password",
                thresholds = AlarmRule(highThreshold = 210, lowThreshold = 70, urgentLowThreshold = 55),
                nightscoutSettings = NightscoutFallbackSettings(
                    enabled = true,
                    baseUrl = "https://alex-ns.example.com",
                    staleThresholdMinutes = 15,
                ),
                nightscoutSecret = "alex-ns-secret",
            )
            advanceUntilIdle()

            val created = vm.uiState.value.accounts.single()

            // Edit thresholds and Nightscout stale threshold while leaving credentials blank -> preserved
            vm.saveGlucoseAccount(
                accountId = created.account.id,
                subject = GlucoseSubjectType.OTHER,
                displayName = "Alex K.",
                enabled = true,
                shareUsername = null,
                sharePassword = null,
                clearShareCredentials = false,
                thresholds = AlarmRule(highThreshold = 230, lowThreshold = 75, urgentLowThreshold = 58),
                nightscoutSettings = NightscoutFallbackSettings(
                    enabled = true,
                    baseUrl = "https://alex-ns.example.com",
                    staleThresholdMinutes = 25,
                ),
                nightscoutSecret = null,
                clearNightscoutSecret = false,
            )
            advanceUntilIdle()

            val updated = vm.uiState.value.accounts.single()
            assertEquals("Alex K.", updated.account.resolvedDisplayName)
            assertEquals(230, updated.account.thresholds.highThreshold)
            assertEquals(25, updated.account.nightscout.staleThresholdMinutes)
            assertTrue(updated.hasShareCredentials)
            assertTrue(updated.hasNightscoutSecret)
            assertEquals("alex-secret-password", credStore.getSharePassword(created.account.id))
            assertEquals("alex-ns-secret", credStore.getNightscoutSecret(created.account.id))

            // Toggle enabled flag off and back on
            vm.setGlucoseAccountEnabled(created.account.id, false)
            advanceUntilIdle()
            assertFalse(vm.uiState.value.accounts.single().account.enabled)

            vm.setGlucoseAccountEnabled(created.account.id, true)
            advanceUntilIdle()
            assertTrue(vm.uiState.value.accounts.single().account.enabled)

            // Explicitly clear both Share and Nightscout credentials
            vm.saveGlucoseAccount(
                accountId = created.account.id,
                subject = GlucoseSubjectType.OTHER,
                displayName = "Alex K.",
                enabled = true,
                shareUsername = null,
                sharePassword = null,
                clearShareCredentials = true,
                thresholds = updated.account.thresholds,
                nightscoutSettings = updated.account.nightscout,
                nightscoutSecret = null,
                clearNightscoutSecret = true,
            )
            advanceUntilIdle()

            val cleared = vm.uiState.value.accounts.single()
            assertFalse(cleared.hasShareCredentials)
            assertFalse(cleared.hasNightscoutSecret)
            assertNull(credStore.getSharePassword(created.account.id))
            assertNull(credStore.getNightscoutSecret(created.account.id))

            job.cancel()
        }

    @Test
    fun deleteAccount_wipesCredentialsAndFallsBackActiveSubjectToRemainingPrimary() =
        runTest(testDispatcher) {
            val credStore = InMemoryGlucoseAccountCredentialStore()
            val accountRepo = FakeGlucoseAccountRepository(credStore)
            val glucoseRepo = FakeMultiAccountGlucoseRepository()
            val vm = createViewModel(
                glucoseRepo = glucoseRepo,
                accountRepo = accountRepo,
                accountCredStore = credStore,
            )
            val job = startCollecting(vm)
            advanceUntilIdle()

            vm.saveGlucoseAccount(
                accountId = null,
                subject = GlucoseSubjectType.SELF,
                displayName = null,
                enabled = true,
                shareUsername = "self@example.com",
                sharePassword = "self-pass",
                thresholds = AlarmRule(),
                nightscoutSettings = NightscoutFallbackSettings(),
                nightscoutSecret = null,
            )
            vm.saveGlucoseAccount(
                accountId = null,
                subject = GlucoseSubjectType.OTHER,
                displayName = "Maya",
                enabled = true,
                shareUsername = "maya@example.com",
                sharePassword = "maya-pass",
                thresholds = AlarmRule(),
                nightscoutSettings = NightscoutFallbackSettings(
                    enabled = true,
                    baseUrl = "https://maya-ns.example.com",
                ),
                nightscoutSecret = "maya-token",
            )
            advanceUntilIdle()

            val maya = vm.uiState.value.accounts.first { !it.account.isSelf }.account
            vm.selectSubject(maya.toGlucoseSubject())
            advanceUntilIdle()
            assertEquals(maya.subjectId, vm.uiState.value.activeSubject.id)

            vm.deleteGlucoseAccount(maya.id)
            advanceUntilIdle()

            assertEquals(1, vm.uiState.value.accounts.size)
            assertTrue(vm.uiState.value.accounts.single().account.isSelf)
            assertNull(credStore.getSharePassword(maya.id))
            assertNull(credStore.getNightscoutSecret(maya.id))
            assertEquals(GlucoseSubject.SELF_SUBJECT_ID, vm.uiState.value.activeSubject.id)

            job.cancel()
        }

    @Test
    fun testAccountNightscoutConnection_reusesSavedAccountSecretAndMapsErrorsWithoutLeakingSecret() =
        runTest(testDispatcher) {
            val credStore = InMemoryGlucoseAccountCredentialStore()
            val accountRepo = FakeGlucoseAccountRepository(credStore)
            val savedSecret = "per-account-secret-999"
            credStore.saveNightscoutSecret("acct-maya", savedSecret)

            var lastTestedConfig: NightscoutConfig? = null
            var nextResult: Result<List<GlucoseReading>> = Result.success(
                listOf(
                    GlucoseReading(
                        value = 122,
                        timestamp = 1_700_000_000_000L,
                        trend = Trend.Flat,
                        source = GlucoseDataSource.NIGHTSCOUT,
                    ),
                ),
            )

            val vm = createViewModel(
                accountRepo = accountRepo,
                accountCredStore = credStore,
                tester = { config ->
                    lastTestedConfig = config
                    nextResult
                },
            )
            val job = startCollecting(vm)
            advanceUntilIdle()

            // Blank secret input reuses saved encrypted secret for acct-maya
            vm.testAccountNightscoutConnection(
                accountId = "acct-maya",
                baseUrl = "https://maya-ns.example.com",
                apiSecretInput = null,
                clearSecret = false,
            )
            advanceUntilIdle()
            assertEquals(savedSecret, lastTestedConfig?.apiSecret)
            assertEquals(NightscoutConnectionState.Reachable(1), vm.uiState.value.accountNightscoutTestState)

            // 401 maps to Unauthorized without leaking secret
            nextResult = Result.failure(NightscoutApiException.AuthenticationException(401, "Unauthorized"))
            vm.testAccountNightscoutConnection(
                accountId = "acct-maya",
                baseUrl = "https://maya-ns.example.com",
                apiSecretInput = null,
            )
            advanceUntilIdle()
            val unauthorized = vm.uiState.value.accountNightscoutTestState
            assertTrue(unauthorized is NightscoutConnectionState.Unauthorized)
            assertFalse((unauthorized as NightscoutConnectionState.Unauthorized).detail.contains(savedSecret))

            // Invalid URL short-circuits immediately
            vm.testAccountNightscoutConnection(
                accountId = "acct-maya",
                baseUrl = "not-a-url",
                apiSecretInput = null,
            )
            advanceUntilIdle()
            assertTrue(vm.uiState.value.accountNightscoutTestState is NightscoutConnectionState.InvalidUrl)

            vm.resetAccountNightscoutTestState()
            advanceUntilIdle()
            assertEquals(NightscoutConnectionState.Idle, vm.uiState.value.accountNightscoutTestState)

            job.cancel()
        }

    @Test
    fun glucoseAccountItemUi_toStringRedactsShareUsername() {
        val item = GlucoseAccountItemUi(
            account = GlucoseAccount.other(displayName = "Maya"),
            hasShareCredentials = true,
            shareUsername = "sensitive-user@example.com",
            hasNightscoutSecret = true,
        )
        val rendered = item.toString()
        assertFalse(rendered.contains("sensitive-user@example.com"))
        assertTrue(rendered.contains("hasShareCredentials=true"))
        assertTrue(rendered.contains("hasNightscoutSecret=true"))
    }

    @Test
    fun init_prefersEnabledSelfAccountOnDeckWhenMultipleAccountsExist() = runTest(testDispatcher) {
        val credStore = InMemoryGlucoseAccountCredentialStore()
        val accountRepo = FakeGlucoseAccountRepository(credStore)
        val glucoseRepo = FakeMultiAccountGlucoseRepository()
        val self = GlucoseAccount.self(enabled = true)
        val maya = GlucoseAccount.other(displayName = "Maya", id = "acct_maya", enabled = true)
        accountRepo.saveAccount(maya, null, null)
        accountRepo.saveAccount(self, null, null)
        // Simulate previous active subject having been OTHER ("Maya")
        glucoseRepo.setActiveSubject(maya.toGlucoseSubject())

        val vm = createViewModel(
            glucoseRepo = glucoseRepo,
            accountRepo = accountRepo,
            accountCredStore = credStore,
        )
        val job = startCollecting(vm)
        advanceUntilIdle()

        assertEquals(GlucoseSubject.SELF_SUBJECT_ID, vm.uiState.value.activeSubject.id)
        assertEquals(listOf("You", "Maya"), vm.uiState.value.knownSubjects.map { it.resolvedDisplayName })

        // Explicit user switch to Maya sticks
        vm.selectSubject(maya.toGlucoseSubject())
        advanceUntilIdle()
        assertEquals(maya.subjectId, vm.uiState.value.activeSubject.id)

        job.cancel()
    }

    @Test
    fun startFollowing_succeedsWithMultiAccountCredentialsEvenWhenLegacyCredentialsEmpty() =
        runTest(testDispatcher) {
            val credStore = InMemoryGlucoseAccountCredentialStore()
            val accountRepo = FakeGlucoseAccountRepository(credStore)
            val selfAccount = GlucoseAccount.self(enabled = true)
            accountRepo.saveAccount(
                account = selfAccount,
                shareCredentials = ShareCredentials("self@neon.test", "secret-pass"),
            )
            val controller = MinimalFollowerController()
            val vm = createViewModel(
                accountRepo = accountRepo,
                accountCredStore = credStore,
                followerController = controller,
            )
            val job = startCollecting(vm)
            advanceUntilIdle()

            vm.startFollowing()
            advanceUntilIdle()

            assertEquals(1, controller.startCount)
            assertTrue(vm.uiState.value.isFollowing)
            assertNull(vm.uiState.value.error)

            job.cancel()
        }

    @Test
    fun refresh_pollsEnabledAccountsAndIsolatesFailureToFailingSubject() =
        runTest(testDispatcher) {
            val now = 1_700_000_000_000L
            val credStore = InMemoryGlucoseAccountCredentialStore()
            val accountRepo = FakeGlucoseAccountRepository(credStore)
            val selfAccount = GlucoseAccount.self(enabled = true)
            val mayaAccount = GlucoseAccount.other(displayName = "Maya", id = "acct_maya", enabled = true)
            accountRepo.saveAccount(selfAccount, ShareCredentials("self@neon.test", "pw1"))
            accountRepo.saveAccount(mayaAccount, ShareCredentials("maya@neon.test", "pw2"))

            val glucoseRepo = FakeMultiAccountGlucoseRepository()
            glucoseRepo.perAccountRefreshResults[selfAccount.id] = GlucoseRefreshResult.RequestFailed(
                reason = GlucoseRefreshFailureReason.NETWORK_ERROR,
                message = "Timeout",
            )
            glucoseRepo.perAccountRefreshResults[mayaAccount.id] = GlucoseRefreshResult.NewData(
                latestReading = GlucoseReading(
                    value = 112,
                    timestamp = now - 60_000L,
                    trend = Trend.Flat,
                    subjectId = mayaAccount.subjectId,
                ),
                newReadingCount = 1,
                polledAtMillis = now,
            )

            val vm = createViewModel(
                glucoseRepo = glucoseRepo,
                accountRepo = accountRepo,
                accountCredStore = credStore,
            )
            val job = startCollecting(vm)
            advanceUntilIdle()

            vm.refresh()
            advanceUntilIdle()

            assertEquals(1, glucoseRepo.refreshAllEnabledCount)
            assertTrue(vm.uiState.value.error is GlucoseError.ShareUnreachable)

            // Switching to Maya must not leak SELF's refresh error onto Maya's surface
            vm.selectSubject(mayaAccount.toGlucoseSubject())
            advanceUntilIdle()
            assertNull(vm.uiState.value.error)

            job.cancel()
        }

    @Test
    fun snooze_forwardsActiveAccountIdPersistsSnoozeAndIsolatesAcrossSubjects() =
        runTest(testDispatcher) {
            val now = 1_700_000_000_000L
            val credStore = InMemoryGlucoseAccountCredentialStore()
            val accountRepo = FakeGlucoseAccountRepository(credStore)
            val selfAccount = GlucoseAccount.self(enabled = true)
            val mayaAccount = GlucoseAccount.other(displayName = "Maya", id = "acct_maya", enabled = true)
            accountRepo.saveAccount(selfAccount, ShareCredentials("self@neon.test", "pw1"))
            accountRepo.saveAccount(mayaAccount, ShareCredentials("maya@neon.test", "pw2"))

            val glucoseRepo = FakeMultiAccountGlucoseRepository()
            glucoseRepo.latestBySubjectId[selfAccount.subjectId] = GlucoseReading(
                value = 50,
                timestamp = now - 60_000L,
                trend = Trend.DoubleDown,
                subjectId = selfAccount.subjectId,
            )
            glucoseRepo.latestBySubjectId[mayaAccount.subjectId] = GlucoseReading(
                value = 52,
                timestamp = now - 60_000L,
                trend = Trend.DoubleDown,
                subjectId = mayaAccount.subjectId,
            )

            val controller = MinimalFollowerController(initialFollowing = true)
            val snoozeStore = FakeSnoozeStore()
            val vm = createViewModel(
                glucoseRepo = glucoseRepo,
                accountRepo = accountRepo,
                accountCredStore = credStore,
                followerController = controller,
                snoozeStore = snoozeStore,
            )
            val job = startCollecting(vm)
            advanceUntilIdle()

            // Switch to Maya and verify her alarm is Active
            vm.selectSubject(mayaAccount.toGlucoseSubject())
            advanceUntilIdle()
            assertTrue(vm.uiState.value.alarmDecision?.state is AlarmState.Active)

            // Snooze Maya's alarm
            vm.snooze(minutes = 20)
            advanceUntilIdle()

            assertEquals(1, controller.snoozeRequests.size)
            assertEquals(Triple(20, AlarmReason.URGENT_LOW, mayaAccount.id), controller.snoozeRequests.single())
            assertTrue(vm.uiState.value.alarmDecision?.state is AlarmState.Snoozed)
            assertNotNull(snoozeStore.snoozes.value[mayaAccount.subjectId])
            assertNull(snoozeStore.snoozes.value[selfAccount.subjectId])

            // Switching back to SELF must still show SELF's Active alarm (not Maya's snooze)
            vm.selectSubject(selfAccount.toGlucoseSubject())
            advanceUntilIdle()
            assertTrue(vm.uiState.value.alarmDecision?.state is AlarmState.Active)

            job.cancel()
        }

    private fun createViewModel(
        glucoseRepo: FakeMultiAccountGlucoseRepository = FakeMultiAccountGlucoseRepository(),
        accountRepo: FakeGlucoseAccountRepository = FakeGlucoseAccountRepository(
            InMemoryGlucoseAccountCredentialStore(),
        ),
        accountCredStore: InMemoryGlucoseAccountCredentialStore = InMemoryGlucoseAccountCredentialStore(),
        tester: suspend (NightscoutConfig) -> Result<List<GlucoseReading>> = { Result.success(emptyList()) },
        followerController: MinimalFollowerController = MinimalFollowerController(),
        snoozeStore: GlucoseAlarmSnoozeStore = FakeSnoozeStore(),
    ): GlucoseViewModel {
        val ticker = MutableSharedFlow<Unit>(replay = 1).apply { tryEmit(Unit) }
        return GlucoseViewModel(
            glucoseRepository = glucoseRepo,
            followerController = followerController,
            alarmPreferences = MinimalAlarmPreferences(),
            credentialStore = MinimalDexcomCredentials(),
            nowMillis = { 1_700_000_000_000L },
            evaluationTicker = ticker,
            nightscoutPreferences = MinimalNightscoutPreferences(),
            nightscoutCredentialStore = MinimalNightscoutCredentials(),
            nightscoutTester = tester,
            accountRepository = accountRepo,
            accountCredentialStore = accountCredStore,
            snoozeStore = snoozeStore,
        )
    }

    private fun TestScope.startCollecting(viewModel: GlucoseViewModel) =
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }

    private class FakeGlucoseAccountRepository(
        private val credentialStore: InMemoryGlucoseAccountCredentialStore,
    ) : GlucoseAccountRepository {
        private val accountsFlow = MutableStateFlow<List<GlucoseAccount>>(emptyList())
        var forceDuplicateSelfOnNewSave: Boolean = false

        override fun observeAccounts(): Flow<List<GlucoseAccount>> =
            accountsFlow.map { it.sortedWith(GlucoseAccount.Comparator) }

        override suspend fun getAccounts(): List<GlucoseAccount> =
            accountsFlow.value.sortedWith(GlucoseAccount.Comparator)

        override suspend fun getAccount(accountId: String): GlucoseAccount? =
            accountsFlow.value.firstOrNull { it.id == accountId }

        override suspend fun getAccountBySubjectId(subjectId: String): GlucoseAccount? =
            accountsFlow.value.firstOrNull { it.subjectId == subjectId }

        override suspend fun getSelfAccount(): GlucoseAccount? =
            accountsFlow.value.firstOrNull { it.isSelf }

        override suspend fun getPrimaryAccount(): GlucoseAccount? =
            GlucoseAccount.selectPrimary(accountsFlow.value)

        override suspend fun saveAccount(
            account: GlucoseAccount,
            shareCredentials: ShareCredentials?,
            nightscoutSecret: String?,
        ): Result<GlucoseAccount> {
            val current = accountsFlow.value.toMutableList()
            val existingIdx = current.indexOfFirst { it.id == account.id }
            if (account.isSelf) {
                val otherSelf = current.firstOrNull {
                    it.isSelf && (it.id != account.id || forceDuplicateSelfOnNewSave)
                }
                if (otherSelf != null) {
                    return Result.failure(
                        GlucoseAccountValidationException.DuplicateSelfAccount(otherSelf.id),
                    )
                }
            }
            if (account.subject == GlucoseSubjectType.OTHER && account.displayName.isNullOrBlank()) {
                return Result.failure(GlucoseAccountValidationException.BlankOtherDisplayName())
            }
            if (existingIdx < 0 && current.size >= GlucoseAccount.MAX_ACCOUNTS) {
                return Result.failure(
                    GlucoseAccountValidationException.MaxAccountsReached(GlucoseAccount.MAX_ACCOUNTS),
                )
            }

            if (existingIdx >= 0) {
                current[existingIdx] = account
            } else {
                current.add(account)
            }
            accountsFlow.value = current.sortedWith(GlucoseAccount.Comparator)

            if (shareCredentials != null) {
                credentialStore.saveShareCredentials(
                    accountId = account.id,
                    username = shareCredentials.username,
                    password = shareCredentials.password,
                )
            }
            if (nightscoutSecret != null) {
                if (nightscoutSecret.isBlank()) {
                    credentialStore.clearNightscoutSecret(account.id)
                } else {
                    credentialStore.saveNightscoutSecret(account.id, nightscoutSecret)
                }
            }
            return Result.success(account)
        }

        override suspend fun setAccountEnabled(
            accountId: String,
            enabled: Boolean,
        ): Result<GlucoseAccount> {
            val current = accountsFlow.value.toMutableList()
            val idx = current.indexOfFirst { it.id == accountId }
            if (idx < 0) {
                return Result.failure(GlucoseAccountValidationException.AccountNotFound(accountId))
            }
            val updated = current[idx].copy(enabled = enabled)
            current[idx] = updated
            accountsFlow.value = current.sortedWith(GlucoseAccount.Comparator)
            return Result.success(updated)
        }

        override suspend fun deleteAccount(accountId: String) {
            accountsFlow.value = accountsFlow.value.filterNot { it.id == accountId }
            credentialStore.clearAllForAccount(accountId)
        }

        override suspend fun replaceAllAccounts(
            accounts: List<GlucoseAccount>,
        ): Result<List<GlucoseAccount>> {
            accountsFlow.value = accounts.sortedWith(GlucoseAccount.Comparator)
            return Result.success(accountsFlow.value)
        }

        override fun getCredentialStatus(accountId: String): GlucoseAccountCredentialStatus =
            GlucoseAccountCredentialStatus(
                accountId = accountId,
                hasShareCredentials = credentialStore.hasShareCredentials(accountId),
                shareUsername = credentialStore.getShareUsername(accountId),
                hasNightscoutSecret = credentialStore.hasNightscoutSecret(accountId),
            )

        override suspend fun saveShareCredentials(accountId: String, credentials: ShareCredentials) {
            credentialStore.saveShareCredentials(
                accountId = accountId,
                username = credentials.username,
                password = credentials.password,
            )
        }

        override suspend fun clearShareCredentials(accountId: String) {
            credentialStore.clearShareCredentials(accountId)
        }

        override suspend fun saveNightscoutSecret(accountId: String, secret: String) {
            credentialStore.saveNightscoutSecret(accountId, secret)
        }

        override suspend fun clearNightscoutSecret(accountId: String) {
            credentialStore.clearNightscoutSecret(accountId)
        }
    }

    private class FakeMultiAccountGlucoseRepository : GlucoseRepository {
        private val activeSubjectFlow = MutableStateFlow(GlucoseSubject.self())
        val refreshedAccountIds = mutableListOf<String>()
        var refreshAllEnabledCount: Int = 0
        val perAccountRefreshResults = mutableMapOf<String, GlucoseRefreshResult>()
        val latestBySubjectId = mutableMapOf<String, GlucoseReading>()

        override val lastSuccessfulPoll: StateFlow<Long?> = MutableStateFlow(null)
        override val activeSource: StateFlow<GlucoseDataSource?> = MutableStateFlow(null)
        override val fallbackStatus: StateFlow<NightscoutFallbackStatus> =
            MutableStateFlow(NightscoutFallbackStatus.Idle)
        override val accountPollStates: StateFlow<Map<String, AccountPollState>> =
            MutableStateFlow(emptyMap())

        override fun observeActiveSubject(): Flow<GlucoseSubject> = activeSubjectFlow
        override suspend fun setActiveSubject(subject: GlucoseSubject) {
            activeSubjectFlow.value = subject
        }

        override fun observeLatest(): Flow<GlucoseReading?> =
            activeSubjectFlow.map { subject -> latestBySubjectId[subject.id] }

        override suspend fun refresh(): GlucoseRefreshResult = GlucoseRefreshResult.NoNewData(0L)
        override suspend fun refreshAccount(account: GlucoseAccount): GlucoseRefreshResult {
            refreshedAccountIds.add(account.id)
            return perAccountRefreshResults[account.id]
                ?: GlucoseRefreshResult.NoNewData(1_700_000_000_000L)
        }

        override suspend fun refreshAllEnabledAccounts(): Map<String, GlucoseRefreshResult> {
            refreshAllEnabledCount++
            return perAccountRefreshResults.toMap()
        }

        override suspend fun getHistory(hours: Int): List<GlucoseReading> =
            listOfNotNull(latestBySubjectId[activeSubjectFlow.value.id])
    }

    private class FakeSnoozeStore : GlucoseAlarmSnoozeStore {
        val snoozes = MutableStateFlow<Map<String, AlarmState.Snoozed>>(emptyMap())
        override fun observeSnoozedAlarms(): Flow<Map<String, AlarmState.Snoozed>> = snoozes
        override suspend fun recordSnooze(subjectId: String, snooze: AlarmState.Snoozed) {
            snoozes.value = snoozes.value + (subjectId to snooze)
        }

        override suspend fun clearSnooze(subjectId: String) {
            snoozes.value = snoozes.value - subjectId
        }
    }

    private class MinimalFollowerController(
        initialFollowing: Boolean = false,
    ) : GlucoseFollowerController {
        private val following = MutableStateFlow(initialFollowing)
        var startCount: Int = 0
        val snoozeRequests = mutableListOf<Triple<Int, AlarmReason?, String?>>()

        override val isFollowing: Flow<Boolean> = following
        override suspend fun startFollowing() {
            startCount++
            following.value = true
        }

        override suspend fun stopFollowing() {
            following.value = false
        }

        override suspend fun snoozeAlarm(
            minutes: Int,
            reason: AlarmReason?,
            accountId: String?,
        ) {
            snoozeRequests.add(Triple(minutes, reason, accountId))
        }

        override suspend fun triggerTestAlarm(reason: AlarmReason) = Unit
    }

    private class MinimalAlarmPreferences : GlucoseAlarmPreferences {
        override val alarmRule: Flow<AlarmRule> = MutableStateFlow(AlarmRule())
        override val snoozeMinutes: Flow<Int> = MutableStateFlow(15)
        override suspend fun setAlarmRule(rule: AlarmRule) = Unit
        override suspend fun setSnoozeMinutes(minutes: Int) = Unit
    }

    private class MinimalDexcomCredentials : DexcomCredentialStore {
        override fun save(username: String, password: String) = Unit
        override fun getUsername(): String? = null
        override fun getPassword(): String? = null
        override fun clear() = Unit
        override fun getAccountId(): String? = null
        override fun saveAccountId(accountId: String) = Unit
        override fun getSessionId(): String? = null
        override fun saveSessionId(sessionId: String) = Unit
        override fun clearSession() = Unit
    }

    private class MinimalNightscoutPreferences : NightscoutFallbackPreferences {
        override val nightscoutSettings: Flow<NightscoutFallbackSettings> =
            MutableStateFlow(NightscoutFallbackSettings())
        override suspend fun setNightscoutSettings(settings: NightscoutFallbackSettings) = Unit
    }

    private class MinimalNightscoutCredentials : NightscoutCredentialStore {
        override fun saveApiSecret(secret: String) = Unit
        override fun getApiSecret(): String? = null
        override fun clear() = Unit
    }
}
