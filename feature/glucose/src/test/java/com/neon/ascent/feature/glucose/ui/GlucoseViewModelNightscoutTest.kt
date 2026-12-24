package com.neon.ascent.feature.glucose.ui

import com.neon.ascent.core.data.glucose.DexcomCredentialStore
import com.neon.ascent.core.data.glucose.NightscoutApiException
import com.neon.ascent.core.data.glucose.NightscoutConfig
import com.neon.ascent.core.data.glucose.NightscoutCredentialStore
import com.neon.ascent.core.domain.alarm.AlarmReason
import com.neon.ascent.core.domain.alarm.AlarmRule
import com.neon.ascent.core.domain.glucose.GlucoseAlarmPreferences
import com.neon.ascent.core.domain.glucose.GlucoseDataSource
import com.neon.ascent.core.domain.glucose.GlucoseFollowerController
import com.neon.ascent.core.domain.glucose.GlucoseReading
import com.neon.ascent.core.domain.glucose.GlucoseRefreshResult
import com.neon.ascent.core.domain.glucose.GlucoseRepository
import com.neon.ascent.core.domain.glucose.NightscoutFallbackFailureReason
import com.neon.ascent.core.domain.glucose.NightscoutFallbackPreferences
import com.neon.ascent.core.domain.glucose.NightscoutFallbackSettings
import com.neon.ascent.core.domain.glucose.NightscoutFallbackStatus
import com.neon.ascent.core.domain.glucose.Trend
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class GlucoseViewModelNightscoutTest {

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
    fun saveNightscoutSettings_persistsPrefsAndEncryptedSecret_andReportsReachable() =
        runTest(testDispatcher) {
            val nsPrefs = FakeNightscoutPreferences()
            val nsCreds = FakeNightscoutCredentialStore()
            var testedConfig: NightscoutConfig? = null

            val vm = createViewModel(
                nsPrefs = nsPrefs,
                nsCreds = nsCreds,
                tester = { config ->
                    testedConfig = config
                    Result.success(
                        listOf(
                            GlucoseReading(
                                value = 116,
                                timestamp = 1_700_000_000_000L,
                                trend = Trend.Flat,
                                source = GlucoseDataSource.NIGHTSCOUT,
                            ),
                        ),
                    )
                },
            )
            val job = startCollecting(vm)
            advanceUntilIdle()

            vm.saveNightscoutSettings(
                baseUrl = "https://my-ns.example.com",
                apiSecretInput = "top-secret-key",
                enabled = true,
                staleThresholdMinutes = 20,
            )
            advanceUntilIdle()

            val state = vm.uiState.value
            assertTrue(state.nightscoutSettings.enabled)
            assertEquals("https://my-ns.example.com", state.nightscoutSettings.baseUrl)
            assertEquals(20, state.nightscoutSettings.staleThresholdMinutes)
            assertTrue(state.hasNightscoutSecret)
            assertEquals("top-secret-key", nsCreds.getApiSecret())
            assertEquals("top-secret-key", testedConfig?.apiSecret)
            assertEquals(NightscoutConnectionState.Reachable(readingCount = 1), state.nightscoutConnectionState)

            job.cancel()
        }

    @Test
    fun testNightscoutConnection_maps401TimeoutAndUnreachableCleanlyWithoutLeakingSecrets() =
        runTest(testDispatcher) {
            val secret = "super-sensitive-api-secret"
            var nextResult: Result<List<GlucoseReading>> = Result.failure(
                NightscoutApiException.AuthenticationException(401, "Unauthorized"),
            )
            val vm = createViewModel(tester = { nextResult })
            val job = startCollecting(vm)
            advanceUntilIdle()

            vm.testNightscoutConnection("https://my-ns.example.com", secret)
            advanceUntilIdle()
            val authState = vm.uiState.value.nightscoutConnectionState
            assertTrue(authState is NightscoutConnectionState.Unauthorized)
            assertTrue((authState as NightscoutConnectionState.Unauthorized).detail.contains("401"))
            assertFalse(authState.detail.contains(secret))

            nextResult = Result.failure(
                NightscoutApiException.NetworkException("Read timed out", isTimeout = true),
            )
            vm.testNightscoutConnection("https://my-ns.example.com", secret)
            advanceUntilIdle()
            val timeoutState = vm.uiState.value.nightscoutConnectionState
            assertTrue(timeoutState is NightscoutConnectionState.Unreachable)
            assertTrue((timeoutState as NightscoutConnectionState.Unreachable).detail.contains("Timed out"))

            vm.testNightscoutConnection("not-a-valid-url", secret)
            advanceUntilIdle()
            assertTrue(vm.uiState.value.nightscoutConnectionState is NightscoutConnectionState.InvalidUrl)

            job.cancel()
        }

    @Test
    fun saveNightscoutSettings_preservesExistingSecretWhenBlank_andClearRemovesEverything() =
        runTest(testDispatcher) {
            val nsPrefs = FakeNightscoutPreferences(
                NightscoutFallbackSettings(
                    enabled = true,
                    baseUrl = "https://old-ns.example.com",
                    staleThresholdMinutes = 15,
                ),
            )
            val nsCreds = FakeNightscoutCredentialStore("existing-secret")
            var lastTestedSecret: String? = null

            val vm = createViewModel(
                nsPrefs = nsPrefs,
                nsCreds = nsCreds,
                tester = { config ->
                    lastTestedSecret = config.apiSecret
                    Result.success(emptyList())
                },
            )
            val job = startCollecting(vm)
            advanceUntilIdle()

            // Edit URL & threshold without retyping secret -> keeps existing secret
            vm.saveNightscoutSettings(
                baseUrl = "https://new-ns.example.com",
                apiSecretInput = null,
                clearSecret = false,
                enabled = true,
                staleThresholdMinutes = 18,
            )
            advanceUntilIdle()

            assertEquals("existing-secret", nsCreds.getApiSecret())
            assertEquals("existing-secret", lastTestedSecret)
            assertEquals("https://new-ns.example.com", vm.uiState.value.nightscoutSettings.baseUrl)
            assertEquals(18, vm.uiState.value.nightscoutSettings.staleThresholdMinutes)

            // Disable toggle keeps URL and secret
            vm.setNightscoutFallbackEnabled(false)
            advanceUntilIdle()
            assertFalse(vm.uiState.value.nightscoutSettings.enabled)
            assertEquals("https://new-ns.example.com", vm.uiState.value.nightscoutSettings.baseUrl)
            assertTrue(vm.uiState.value.hasNightscoutSecret)

            // Clear removes URL, disables fallback, and wipes secret
            vm.clearNightscoutSettings()
            advanceUntilIdle()
            assertFalse(vm.uiState.value.nightscoutSettings.enabled)
            assertEquals("", vm.uiState.value.nightscoutSettings.baseUrl)
            assertNull(nsCreds.getApiSecret())
            assertFalse(vm.uiState.value.hasNightscoutSecret)
            assertEquals(NightscoutConnectionState.Idle, vm.uiState.value.nightscoutConnectionState)

            job.cancel()
        }

    @Test
    fun backgroundFallbackFailure_surfacesInUiState_andClearsOnManualRetryOrDisable() =
        runTest(testDispatcher) {
            val repo = MinimalGlucoseRepository()
            val nsPrefs = FakeNightscoutPreferences(
                NightscoutFallbackSettings(
                    enabled = true,
                    baseUrl = "https://my-ns.example.com",
                    staleThresholdMinutes = 15,
                ),
            )
            val vm = createViewModel(
                repo = repo,
                nsPrefs = nsPrefs,
                tester = { Result.success(emptyList()) },
            )
            val job = startCollecting(vm)
            advanceUntilIdle()

            // Initial manual test succeeds
            vm.testSavedNightscoutConnection()
            advanceUntilIdle()
            assertEquals(NightscoutConnectionState.Reachable(0), vm.uiState.value.nightscoutConnectionState)

            // Later background poll fails with 401 -> UI surfaces Unauthorized automatically
            repo.mutableFallbackStatus.value = NightscoutFallbackStatus.Failed(
                reason = NightscoutFallbackFailureReason.UNAUTHORIZED,
                httpCode = 401,
                atMillis = 1_700_000_060_000L,
            )
            advanceUntilIdle()
            val bgAuth = vm.uiState.value.nightscoutConnectionState
            assertTrue(bgAuth is NightscoutConnectionState.Unauthorized)
            assertTrue((bgAuth as NightscoutConnectionState.Unauthorized).detail.contains("401"))

            // Background timeout -> surfaces Unreachable with timeout guidance
            repo.mutableFallbackStatus.value = NightscoutFallbackStatus.Failed(
                reason = NightscoutFallbackFailureReason.TIMEOUT,
                atMillis = 1_700_000_120_000L,
            )
            advanceUntilIdle()
            val bgTimeout = vm.uiState.value.nightscoutConnectionState
            assertTrue(bgTimeout is NightscoutConnectionState.Unreachable)
            assertTrue((bgTimeout as NightscoutConnectionState.Unreachable).detail.contains("Timed out"))

            // Disabling fallback clears background status
            vm.setNightscoutFallbackEnabled(false)
            advanceUntilIdle()
            assertEquals(NightscoutFallbackStatus.Idle, repo.fallbackStatus.value)
            assertEquals(NightscoutConnectionState.Idle, vm.uiState.value.nightscoutConnectionState)

            job.cancel()
        }

    @Test
    fun postRestoreTokenReentryHint_surfacesOnlyWhenSecretMissing_andClearsOnDismissOrSuccessfulTest() =
        runTest(testDispatcher) {
            val nsPrefs = FakeNightscoutPreferences(
                initial = NightscoutFallbackSettings(
                    enabled = true,
                    baseUrl = "https://restored-ns.example.com",
                    staleThresholdMinutes = 15,
                ),
                initialTokenReentryPending = true,
            )
            val nsCreds = FakeNightscoutCredentialStore(secret = null)
            val vm = createViewModel(
                nsPrefs = nsPrefs,
                nsCreds = nsCreds,
                tester = { Result.success(emptyList()) },
            )
            val job = startCollecting(vm)
            advanceUntilIdle()

            assertTrue(vm.uiState.value.nightscoutTokenReentryNeeded)

            // Successful test on public site clears re-entry hint automatically
            vm.testSavedNightscoutConnection()
            advanceUntilIdle()
            assertFalse(vm.uiState.value.nightscoutTokenReentryNeeded)

            // Re-enable hint and verify manual dismiss clears it
            nsPrefs.setNightscoutTokenReentryPending(true)
            advanceUntilIdle()
            assertTrue(vm.uiState.value.nightscoutTokenReentryNeeded)

            vm.dismissNightscoutTokenReentryHint()
            advanceUntilIdle()
            assertFalse(vm.uiState.value.nightscoutTokenReentryNeeded)

            job.cancel()
        }

    private fun createViewModel(
        repo: MinimalGlucoseRepository = MinimalGlucoseRepository(),
        nsPrefs: FakeNightscoutPreferences = FakeNightscoutPreferences(),
        nsCreds: FakeNightscoutCredentialStore = FakeNightscoutCredentialStore(),
        tester: suspend (NightscoutConfig) -> Result<List<GlucoseReading>> = { Result.success(emptyList()) },
    ): GlucoseViewModel {
        val ticker = MutableSharedFlow<Unit>(replay = 1).apply { tryEmit(Unit) }
        return GlucoseViewModel(
            glucoseRepository = repo,
            followerController = MinimalFollowerController(),
            alarmPreferences = MinimalAlarmPreferences(),
            credentialStore = MinimalDexcomCredentials(),
            nowMillis = { 1_700_000_000_000L },
            evaluationTicker = ticker,
            nightscoutPreferences = nsPrefs,
            nightscoutCredentialStore = nsCreds,
            nightscoutTester = tester,
        )
    }

    private fun TestScope.startCollecting(viewModel: GlucoseViewModel) =
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }

    private class FakeNightscoutPreferences(
        initial: NightscoutFallbackSettings = NightscoutFallbackSettings(),
        initialTokenReentryPending: Boolean = false,
    ) : NightscoutFallbackPreferences {
        private val flow = MutableStateFlow(initial)
        private val reentryFlow = MutableStateFlow(initialTokenReentryPending)
        override val nightscoutSettings: Flow<NightscoutFallbackSettings> = flow
        override val nightscoutTokenReentryPending: Flow<Boolean> = reentryFlow
        override suspend fun setNightscoutSettings(settings: NightscoutFallbackSettings) {
            flow.value = settings
        }

        override suspend fun setNightscoutTokenReentryPending(pending: Boolean) {
            reentryFlow.value = pending
        }
    }

    private class FakeNightscoutCredentialStore(
        private var secret: String? = null,
    ) : NightscoutCredentialStore {
        override fun saveApiSecret(secret: String) {
            this.secret = secret.trim().takeIf { it.isNotEmpty() }
        }

        override fun getApiSecret(): String? = secret?.takeIf { it.isNotBlank() }

        override fun clear() {
            secret = null
        }
    }

    private class MinimalGlucoseRepository : GlucoseRepository {
        val mutableFallbackStatus =
            MutableStateFlow<NightscoutFallbackStatus>(NightscoutFallbackStatus.Idle)

        override val lastSuccessfulPoll: StateFlow<Long?> = MutableStateFlow(null)
        override val activeSource: StateFlow<GlucoseDataSource?> = MutableStateFlow(null)
        override val fallbackStatus: StateFlow<NightscoutFallbackStatus> = mutableFallbackStatus
        override fun clearFallbackStatus() {
            mutableFallbackStatus.value = NightscoutFallbackStatus.Idle
        }

        override fun observeLatest(): Flow<GlucoseReading?> = MutableStateFlow(null)
        override suspend fun refresh(): GlucoseRefreshResult = GlucoseRefreshResult.NoNewData(0L)
        override suspend fun getHistory(hours: Int): List<GlucoseReading> = emptyList()
    }

    private class MinimalFollowerController : GlucoseFollowerController {
        override val isFollowing: Flow<Boolean> = MutableStateFlow(false)
        override suspend fun startFollowing() = Unit
        override suspend fun stopFollowing() = Unit
        override suspend fun snoozeAlarm(
            minutes: Int,
            reason: AlarmReason?,
            accountId: String?,
        ) = Unit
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
        override fun getUsername(): String? = "user@example.com"
        override fun getPassword(): String? = "pass"
        override fun clear() = Unit
        override fun getAccountId(): String? = null
        override fun saveAccountId(accountId: String) = Unit
        override fun getSessionId(): String? = null
        override fun saveSessionId(sessionId: String) = Unit
        override fun clearSession() = Unit
    }
}
