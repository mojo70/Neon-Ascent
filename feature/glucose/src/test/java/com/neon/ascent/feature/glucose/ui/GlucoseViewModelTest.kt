package com.neon.ascent.feature.glucose.ui

import com.neon.ascent.core.data.glucose.DexcomCredentialStore
import com.neon.ascent.core.data.glucose.ShareApiException
import com.neon.ascent.core.domain.alarm.AlarmReason
import com.neon.ascent.core.domain.alarm.AlarmRule
import com.neon.ascent.core.domain.alarm.AlarmState
import com.neon.ascent.core.domain.glucose.GlucoseAlarmPreferences
import com.neon.ascent.core.domain.glucose.GlucoseFollowerController
import com.neon.ascent.core.domain.glucose.GlucoseReading
import com.neon.ascent.core.domain.glucose.GlucoseRepository
import com.neon.ascent.core.domain.glucose.Trend
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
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
class GlucoseViewModelTest {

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
    fun uiState_startsLoadingAndCombinesLatestHistoryFollowingFlagRuleAndAlarmDecision() =
        runTest(testDispatcher) {
            val now = 1_700_000_000_000L
            val latest = GlucoseReading(value = 112, timestamp = now - 60_000L, trend = Trend.Flat)
            val older = GlucoseReading(value = 108, timestamp = now - 6 * 60_000L, trend = Trend.Flat)
            val repository = FakeGlucoseRepository(initialLatest = latest, historyReadings = listOf(latest, older))
            val controller = FakeGlucoseFollowerController(initialFollowing = true)
            val preferences = FakeGlucoseAlarmPreferences(initialRule = AlarmRule(highThreshold = 190))
            val credentials = FakeDexcomCredentialStore(username = "parent@example.com", password = "secret")
            val ticker = MutableSharedFlow<Unit>(replay = 1).apply { tryEmit(Unit) }

            val viewModel = GlucoseViewModel(
                glucoseRepository = repository,
                followerController = controller,
                alarmPreferences = preferences,
                credentialStore = credentials,
                nowMillis = { now },
                evaluationTicker = ticker,
            )

            assertTrue(viewModel.uiState.value.isLoading)

            val collectJob = startCollecting(viewModel)
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertFalse(state.isLoading)
            assertEquals(latest, state.latest)
            assertEquals(listOf(latest, older), state.history)
            assertTrue(state.isFollowing)
            assertEquals(190, state.rule.highThreshold)
            assertEquals(AlarmState.Idle, state.alarmDecision?.state)
            assertNull(state.error)
            assertEquals(latest.timestamp, state.lastUpdatedMillis)
            assertEquals(GlucoseViewModel.DEFAULT_HISTORY_HOURS, repository.lastRequestedHistoryHours)

            collectJob.cancel()
        }

    @Test
    fun startAndStopFollowing_delegateToControllerAndUpdateState() = runTest(testDispatcher) {
        val now = 1_700_000_000_000L
        val repository = FakeGlucoseRepository(
            initialLatest = GlucoseReading(value = 105, timestamp = now - 30_000L),
        )
        val controller = FakeGlucoseFollowerController(initialFollowing = false)
        val preferences = FakeGlucoseAlarmPreferences()
        val credentials = FakeDexcomCredentialStore(username = "user", password = "pw")
        val ticker = MutableSharedFlow<Unit>(replay = 1).apply { tryEmit(Unit) }

        val viewModel = GlucoseViewModel(
            glucoseRepository = repository,
            followerController = controller,
            alarmPreferences = preferences,
            credentialStore = credentials,
            nowMillis = { now },
            evaluationTicker = ticker,
        )

        val collectJob = startCollecting(viewModel)
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.isFollowing)

        viewModel.startFollowing()
        advanceUntilIdle()
        assertEquals(1, controller.startCount)
        assertTrue(viewModel.uiState.value.isFollowing)

        viewModel.stopFollowing()
        advanceUntilIdle()
        assertEquals(1, controller.stopCount)
        assertFalse(viewModel.uiState.value.isFollowing)

        collectJob.cancel()
    }

    @Test
    fun snooze_transitionsActiveAlarmToSnoozedAndExpiresAfterDuration() = runTest(testDispatcher) {
        var now = 1_700_000_000_000L
        val lowReading = GlucoseReading(value = 64, timestamp = now - 60_000L, trend = Trend.Down)
        val repository = FakeGlucoseRepository(initialLatest = lowReading, historyReadings = listOf(lowReading))
        val controller = FakeGlucoseFollowerController(initialFollowing = true)
        val preferences = FakeGlucoseAlarmPreferences()
        val credentials = FakeDexcomCredentialStore(username = "user", password = "pw")
        val ticker = MutableSharedFlow<Unit>(replay = 1).apply { tryEmit(Unit) }

        val viewModel = GlucoseViewModel(
            glucoseRepository = repository,
            followerController = controller,
            alarmPreferences = preferences,
            credentialStore = credentials,
            nowMillis = { now },
            evaluationTicker = ticker,
        )

        val collectJob = startCollecting(viewModel)
        advanceUntilIdle()

        val activeState = viewModel.uiState.value.alarmDecision?.state as AlarmState.Active
        assertEquals(AlarmReason.LOW, activeState.reason)

        viewModel.snooze(minutes = 15)
        advanceUntilIdle()

        val snoozedState = viewModel.uiState.value.alarmDecision?.state as AlarmState.Snoozed
        assertEquals(AlarmReason.LOW, snoozedState.previousReason)
        assertEquals(now + 15 * 60_000L, snoozedState.until)
        assertEquals(15 to AlarmReason.LOW, controller.lastSnoozeRequest)

        now += 16 * 60_000L
        val stillLow = GlucoseReading(value = 63, timestamp = now - 60_000L, trend = Trend.Flat)
        repository.emitLatest(stillLow, listOf(stillLow, lowReading))
        advanceUntilIdle()

        val reactivated = viewModel.uiState.value.alarmDecision?.state as AlarmState.Active
        assertEquals(AlarmReason.LOW, reactivated.reason)
        assertTrue(viewModel.uiState.value.alarmDecision?.shouldNotify == true)

        collectJob.cancel()
    }

    @Test
    fun updateThresholds_persistsPartialUpdatesAndReevaluatesAlarm() = runTest(testDispatcher) {
        val now = 1_700_000_000_000L
        val reading = GlucoseReading(value = 175, timestamp = now - 60_000L, trend = Trend.Up)
        val repository = FakeGlucoseRepository(initialLatest = reading, historyReadings = listOf(reading))
        val controller = FakeGlucoseFollowerController()
        val preferences = FakeGlucoseAlarmPreferences(
            initialRule = AlarmRule(highThreshold = 180, lowThreshold = 70, urgentLowThreshold = 55),
        )
        val credentials = FakeDexcomCredentialStore(username = "user", password = "pw")
        val ticker = MutableSharedFlow<Unit>(replay = 1).apply { tryEmit(Unit) }

        val viewModel = GlucoseViewModel(
            glucoseRepository = repository,
            followerController = controller,
            alarmPreferences = preferences,
            credentialStore = credentials,
            nowMillis = { now },
            evaluationTicker = ticker,
        )

        val collectJob = startCollecting(viewModel)
        advanceUntilIdle()
        assertEquals(AlarmState.Idle, viewModel.uiState.value.alarmDecision?.state)

        viewModel.updateThresholds(highThreshold = 170)
        advanceUntilIdle()

        val updatedState = viewModel.uiState.value
        assertEquals(170, updatedState.rule.highThreshold)
        assertEquals(70, updatedState.rule.lowThreshold)
        assertEquals(55, updatedState.rule.urgentLowThreshold)
        val active = updatedState.alarmDecision?.state as AlarmState.Active
        assertEquals(AlarmReason.HIGH, active.reason)

        viewModel.updateThresholds(enabled = false)
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.rule.enabled)
        assertEquals(AlarmState.Idle, viewModel.uiState.value.alarmDecision?.state)

        collectJob.cancel()
    }

    @Test
    fun evaluationTicker_detectsNoDataStalenessTimeout() = runTest(testDispatcher) {
        var now = 1_700_000_000_000L
        val reading = GlucoseReading(value = 110, timestamp = now - 60_000L)
        val repository = FakeGlucoseRepository(initialLatest = reading, historyReadings = listOf(reading))
        val controller = FakeGlucoseFollowerController(initialFollowing = true)
        val preferences = FakeGlucoseAlarmPreferences(initialRule = AlarmRule(noDataTimeoutMinutes = 20))
        val credentials = FakeDexcomCredentialStore(username = "user", password = "pw")
        val ticker = MutableSharedFlow<Unit>(replay = 1).apply { tryEmit(Unit) }

        val viewModel = GlucoseViewModel(
            glucoseRepository = repository,
            followerController = controller,
            alarmPreferences = preferences,
            credentialStore = credentials,
            nowMillis = { now },
            evaluationTicker = ticker,
        )

        val collectJob = startCollecting(viewModel)
        advanceUntilIdle()
        assertEquals(AlarmState.Idle, viewModel.uiState.value.alarmDecision?.state)

        now += 25 * 60_000L
        ticker.emit(Unit)
        advanceUntilIdle()

        val active = viewModel.uiState.value.alarmDecision?.state as AlarmState.Active
        assertEquals(AlarmReason.NO_DATA, active.reason)

        collectJob.cancel()
    }

    @Test
    fun updateRule_sanitizesInvalidBoundsAndPersists() = runTest(testDispatcher) {
        val now = 1_700_000_000_000L
        val reading = GlucoseReading(value = 110, timestamp = now - 60_000L)
        val repository = FakeGlucoseRepository(initialLatest = reading)
        val controller = FakeGlucoseFollowerController()
        val preferences = FakeGlucoseAlarmPreferences()
        val credentials = FakeDexcomCredentialStore(username = "user", password = "pw")
        val ticker = MutableSharedFlow<Unit>(replay = 1).apply { tryEmit(Unit) }

        val viewModel = GlucoseViewModel(
            glucoseRepository = repository,
            followerController = controller,
            alarmPreferences = preferences,
            credentialStore = credentials,
            nowMillis = { now },
            evaluationTicker = ticker,
        )

        val collectJob = startCollecting(viewModel)
        advanceUntilIdle()

        viewModel.updateRule(
            AlarmRule(
                highThreshold = 60,
                lowThreshold = 70,
                urgentLowThreshold = 80,
                noDataTimeoutMinutes = 0,
                enabled = true,
            ),
        )
        advanceUntilIdle()

        val savedRule = viewModel.uiState.value.rule
        assertEquals(70, savedRule.lowThreshold)
        assertEquals(70, savedRule.urgentLowThreshold)
        assertEquals(71, savedRule.highThreshold)
        assertEquals(1, savedRule.noDataTimeoutMinutes)

        collectJob.cancel()
    }

    @Test
    fun missingCredentials_surfacesErrorAndClearsAfterSaveCredentials() = runTest(testDispatcher) {
        val now = 1_700_000_000_000L
        val repository = FakeGlucoseRepository(initialLatest = null)
        val controller = FakeGlucoseFollowerController()
        val preferences = FakeGlucoseAlarmPreferences()
        val credentials = FakeDexcomCredentialStore(username = null, password = null)
        val ticker = MutableSharedFlow<Unit>(replay = 1).apply { tryEmit(Unit) }

        val viewModel = GlucoseViewModel(
            glucoseRepository = repository,
            followerController = controller,
            alarmPreferences = preferences,
            credentialStore = credentials,
            nowMillis = { now },
            evaluationTicker = ticker,
        )

        val collectJob = startCollecting(viewModel)
        advanceUntilIdle()

        assertEquals(GlucoseError.CredentialsMissing, viewModel.uiState.value.error)

        viewModel.saveCredentials("parent@example.com", "secret123")
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.error)
        assertEquals(1, repository.refreshCount)
        assertEquals(now, viewModel.uiState.value.lastUpdatedMillis)

        collectJob.cancel()
    }

    @Test
    fun refreshFailure_surfacesShareUnreachableAndAuthErrorsAndClearsOnRetry() =
        runTest(testDispatcher) {
            var now = 1_700_000_000_000L
            val reading = GlucoseReading(value = 115, timestamp = now - 120_000L)
            val repository = FakeGlucoseRepository(initialLatest = reading)
            val controller = FakeGlucoseFollowerController()
            val preferences = FakeGlucoseAlarmPreferences()
            val credentials = FakeDexcomCredentialStore(username = "user", password = "pw")
            val ticker = MutableSharedFlow<Unit>(replay = 1).apply { tryEmit(Unit) }

            val viewModel = GlucoseViewModel(
                glucoseRepository = repository,
                followerController = controller,
                alarmPreferences = preferences,
                credentialStore = credentials,
                nowMillis = { now },
                evaluationTicker = ticker,
            )

            val collectJob = startCollecting(viewModel)
            advanceUntilIdle()

            repository.nextRefreshResult = Result.failure(
                ShareApiException.NetworkException("Socket timeout"),
            )
            viewModel.refresh()
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.error is GlucoseError.ShareUnreachable)

            repository.nextRefreshResult = Result.failure(
                ShareApiException.AuthenticationException(httpCode = 500, message = "Invalid password"),
            )
            viewModel.refresh()
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.error is GlucoseError.AuthenticationFailed)

            now += 60_000L
            repository.nextRefreshResult = Result.success(Unit)
            viewModel.refresh()
            advanceUntilIdle()
            assertNull(viewModel.uiState.value.error)
            assertEquals(now, viewModel.uiState.value.lastUpdatedMillis)

            collectJob.cancel()
        }

    private fun TestScope.startCollecting(viewModel: GlucoseViewModel) =
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }

    private class FakeGlucoseRepository(
        initialLatest: GlucoseReading? = null,
        private var historyReadings: List<GlucoseReading> = initialLatest?.let(::listOf).orEmpty(),
    ) : GlucoseRepository {
        private val latestFlow = MutableStateFlow(initialLatest)
        var lastRequestedHistoryHours: Int? = null
            private set
        var refreshCount = 0
            private set
        var nextRefreshResult: Result<Unit> = Result.success(Unit)

        fun emitLatest(reading: GlucoseReading?, history: List<GlucoseReading>) {
            historyReadings = history
            latestFlow.value = reading
        }

        override fun observeLatest(): Flow<GlucoseReading?> = latestFlow

        override suspend fun refresh(): Result<Unit> {
            refreshCount++
            return nextRefreshResult
        }

        override suspend fun getHistory(hours: Int): List<GlucoseReading> {
            lastRequestedHistoryHours = hours
            return historyReadings
        }
    }

    private class FakeGlucoseFollowerController(
        initialFollowing: Boolean = false,
    ) : GlucoseFollowerController {
        private val followingFlow = MutableStateFlow(initialFollowing)
        var startCount = 0
            private set
        var stopCount = 0
            private set
        var lastSnoozeRequest: Pair<Int, AlarmReason?>? = null
            private set

        override val isFollowing: Flow<Boolean> = followingFlow

        override suspend fun startFollowing() {
            startCount++
            followingFlow.value = true
        }

        override suspend fun stopFollowing() {
            stopCount++
            followingFlow.value = false
        }

        override suspend fun snoozeAlarm(minutes: Int, reason: AlarmReason?) {
            lastSnoozeRequest = minutes to reason
        }
    }

    private class FakeGlucoseAlarmPreferences(
        initialRule: AlarmRule = AlarmRule(),
        initialSnoozeMinutes: Int = 15,
    ) : GlucoseAlarmPreferences {
        private val ruleFlow = MutableStateFlow(initialRule)
        private val snoozeFlow = MutableStateFlow(initialSnoozeMinutes)

        override val alarmRule: Flow<AlarmRule> = ruleFlow
        override val snoozeMinutes: Flow<Int> = snoozeFlow

        override suspend fun setAlarmRule(rule: AlarmRule) {
            ruleFlow.value = rule
        }

        override suspend fun setSnoozeMinutes(minutes: Int) {
            snoozeFlow.value = minutes
        }
    }

    private class FakeDexcomCredentialStore(
        private var username: String? = null,
        private var password: String? = null,
    ) : DexcomCredentialStore {
        private var accountId: String? = null
        private var sessionId: String? = null

        override fun save(username: String, password: String) {
            this.username = username
            this.password = password
            this.accountId = null
            this.sessionId = null
        }

        override fun getUsername(): String? = username
        override fun getPassword(): String? = password
        override fun clear() {
            username = null
            password = null
            accountId = null
            sessionId = null
        }

        override fun getAccountId(): String? = accountId
        override fun saveAccountId(accountId: String) {
            this.accountId = accountId
        }

        override fun getSessionId(): String? = sessionId
        override fun saveSessionId(sessionId: String) {
            this.sessionId = sessionId
        }

        override fun clearSession() {
            sessionId = null
        }
    }
}
