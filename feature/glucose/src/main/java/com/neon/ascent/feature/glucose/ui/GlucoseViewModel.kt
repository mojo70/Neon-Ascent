package com.neon.ascent.feature.glucose.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.neon.ascent.core.data.glucose.DexcomCredentialStore
import com.neon.ascent.core.domain.alarm.AlarmEngine
import com.neon.ascent.core.domain.alarm.AlarmReason
import com.neon.ascent.core.domain.alarm.AlarmRule
import com.neon.ascent.core.domain.alarm.AlarmState
import com.neon.ascent.core.domain.glucose.GlucoseAlarmPreferences
import com.neon.ascent.core.domain.glucose.GlucoseFollowerController
import com.neon.ascent.core.domain.glucose.GlucoseReading
import com.neon.ascent.core.domain.glucose.GlucoseRefreshFailureReason
import com.neon.ascent.core.domain.glucose.GlucoseRefreshResult
import com.neon.ascent.core.domain.glucose.GlucoseRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

/**
 * ViewModel for the Glucose feature surface.
 *
 * Combines live readings and short-term history from [GlucoseRepository], follower status from
 * [GlucoseFollowerController], persisted [AlarmRule] preferences from [GlucoseAlarmPreferences],
 * sync/credential status from [DexcomCredentialStore], and [AlarmEngine] evaluation into a single
 * [StateFlow] of [GlucoseUiState].
 */
@HiltViewModel
class GlucoseViewModel internal constructor(
    private val glucoseRepository: GlucoseRepository,
    private val followerController: GlucoseFollowerController,
    private val alarmPreferences: GlucoseAlarmPreferences,
    private val credentialStore: DexcomCredentialStore,
    private val alarmEngine: AlarmEngine = AlarmEngine(),
    private val historyHours: Int = DEFAULT_HISTORY_HOURS,
    private val nowMillis: () -> Long = System::currentTimeMillis,
    evaluationTicker: Flow<Unit> = defaultEvaluationTicker(),
) : ViewModel() {

    @Inject
    constructor(
        glucoseRepository: GlucoseRepository,
        followerController: GlucoseFollowerController,
        alarmPreferences: GlucoseAlarmPreferences,
        credentialStore: DexcomCredentialStore,
    ) : this(
        glucoseRepository = glucoseRepository,
        followerController = followerController,
        alarmPreferences = alarmPreferences,
        credentialStore = credentialStore,
        alarmEngine = AlarmEngine(),
        historyHours = DEFAULT_HISTORY_HOURS,
        nowMillis = System::currentTimeMillis,
        evaluationTicker = defaultEvaluationTicker(),
    )

    private data class SyncState(
        val isRefreshing: Boolean = false,
        val syncError: GlucoseError? = null,
        val lastSyncMillis: Long? = null,
        val evaluationCounter: Long = 0L,
    )

    private val alarmStateMutex = Mutex()
    private var currentAlarmState: AlarmState = AlarmState.Idle
    private val syncState = MutableStateFlow(SyncState())

    @OptIn(ExperimentalCoroutinesApi::class)
    private val readingsFlow: Flow<Pair<GlucoseReading?, List<GlucoseReading>>> =
        glucoseRepository.observeLatest().mapLatest { latest ->
            latest to glucoseRepository.getHistory(historyHours)
        }

    private val syncAndPollFlow: Flow<Pair<SyncState, Long?>> = combine(
        syncState,
        glucoseRepository.lastSuccessfulPoll,
    ) { sync, lastPoll ->
        sync to lastPoll
    }

    val uiState: StateFlow<GlucoseUiState> = combine(
        readingsFlow,
        followerController.isFollowing,
        alarmPreferences.alarmRule,
        evaluationTicker,
        syncAndPollFlow,
    ) { (latest, history), isFollowing, rule, _, (sync, lastSuccessfulPoll) ->
        val now = nowMillis()
        val decision = alarmStateMutex.withLock {
            val evaluated = alarmEngine.evaluate(
                latest = latest,
                history = history,
                rule = rule,
                currentState = currentAlarmState,
                now = now,
            )
            currentAlarmState = evaluated.state
            evaluated
        }

        val hasCredentials = credentialStore.hasCredentials()
        val effectiveError = if (!hasCredentials) {
            GlucoseError.CredentialsMissing
        } else {
            sync.syncError
        }

        val effectiveLastSuccessfulPoll = listOfNotNull(
            sync.lastSyncMillis,
            lastSuccessfulPoll,
        ).maxOrNull()

        val lastUpdated = listOfNotNull(
            effectiveLastSuccessfulPoll,
            latest?.timestamp,
        ).maxOrNull()

        val timeoutMillis = rule.noDataTimeoutMinutes.coerceAtLeast(1) * MILLIS_PER_MINUTE
        val isSensorDataMissingOrStale = latest == null || (now - latest.timestamp) > timeoutMillis

        val reliabilityStatus = when {
            !hasCredentials -> GlucoseReliabilityStatus.CREDENTIALS_REQUIRED
            effectiveError is GlucoseError.ShareUnreachable ||
                effectiveError is GlucoseError.AuthenticationFailed ->
                GlucoseReliabilityStatus.SHARE_UNREACHABLE

            isSensorDataMissingOrStale -> GlucoseReliabilityStatus.NO_SENSOR_DATA
            else -> GlucoseReliabilityStatus.HEALTHY
        }

        GlucoseUiState(
            latest = latest,
            history = history,
            alarmDecision = decision,
            isFollowing = isFollowing,
            rule = rule,
            isLoading = false,
            isRefreshing = sync.isRefreshing,
            error = effectiveError,
            lastUpdatedMillis = lastUpdated,
            lastSuccessfulPollMillis = effectiveLastSuccessfulPoll,
            hasCredentials = hasCredentials,
            configuredUsername = if (hasCredentials) credentialStore.getUsername() else null,
            reliabilityStatus = reliabilityStatus,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = GlucoseUiState(isLoading = true),
    )

    /** Enables persistent glucose monitoring and starts the background follower service. */
    fun startFollowing() {
        if (!credentialStore.hasCredentials()) {
            syncState.update {
                it.copy(
                    syncError = GlucoseError.CredentialsMissing,
                    evaluationCounter = it.evaluationCounter + 1L,
                )
            }
            return
        }
        viewModelScope.launch {
            followerController.startFollowing()
        }
    }

    /** Disables glucose monitoring and stops the background follower service. */
    fun stopFollowing() {
        viewModelScope.launch {
            followerController.stopFollowing()
        }
    }

    /** Manually refreshes readings from Dexcom Share and surfaces typed credential/network errors. */
    fun refresh() {
        if (syncState.value.isRefreshing) return

        viewModelScope.launch {
            if (!credentialStore.hasCredentials()) {
                syncState.update {
                    it.copy(
                        isRefreshing = false,
                        syncError = GlucoseError.CredentialsMissing,
                        evaluationCounter = it.evaluationCounter + 1L,
                    )
                }
                return@launch
            }

            syncState.update { it.copy(isRefreshing = true, syncError = null) }

            when (val result = glucoseRepository.refresh()) {
                is GlucoseRefreshResult.NewData -> {
                    syncState.update {
                        it.copy(
                            isRefreshing = false,
                            syncError = null,
                            lastSyncMillis = result.polledAtMillis,
                            evaluationCounter = it.evaluationCounter + 1L,
                        )
                    }
                }

                is GlucoseRefreshResult.NoNewData -> {
                    syncState.update {
                        it.copy(
                            isRefreshing = false,
                            syncError = null,
                            lastSyncMillis = result.polledAtMillis,
                            evaluationCounter = it.evaluationCounter + 1L,
                        )
                    }
                }

                is GlucoseRefreshResult.RequestFailed -> {
                    syncState.update {
                        it.copy(
                            isRefreshing = false,
                            syncError = mapRefreshFailure(result),
                            evaluationCounter = it.evaluationCounter + 1L,
                        )
                    }
                }
            }
        }
    }

    /** Saves Dexcom Share publisher credentials securely and immediately triggers a sync. */
    fun saveCredentials(username: String, password: String) {
        val cleanUser = username.trim()
        if (cleanUser.isBlank() || password.isBlank()) return

        credentialStore.save(cleanUser, password)
        syncState.update {
            it.copy(
                syncError = null,
                evaluationCounter = it.evaluationCounter + 1L,
            )
        }
        refresh()
    }

    /** Clears stored Dexcom Share credentials and stops background following if active. */
    fun clearCredentials() {
        credentialStore.clear()
        viewModelScope.launch {
            followerController.stopFollowing()
        }
        syncState.update {
            it.copy(
                isRefreshing = false,
                syncError = GlucoseError.CredentialsMissing,
                evaluationCounter = it.evaluationCounter + 1L,
            )
        }
    }

    /** Clears transient sync error banners (credential-missing banner remains until configured). */
    fun dismissError() {
        syncState.update { it.copy(syncError = null) }
    }

    /**
     * Snoozes the currently active (or already snoozed) alarm for [minutes] minutes and forwards
     * the snooze request to the background follower service.
     */
    fun snooze(minutes: Int = DEFAULT_SNOOZE_MINUTES) {
        val clampedMinutes = minutes.coerceAtLeast(1)
        viewModelScope.launch {
            val snoozedReason = alarmStateMutex.withLock {
                val reason = when (val state = currentAlarmState) {
                    is AlarmState.Active -> state.reason
                    is AlarmState.Snoozed -> state.previousReason
                    AlarmState.Idle -> null
                } ?: return@withLock null

                val until = nowMillis() + (clampedMinutes * MILLIS_PER_MINUTE)
                currentAlarmState = AlarmState.Snoozed(
                    until = until,
                    previousReason = reason,
                )
                reason
            } ?: return@launch

            syncState.update { it.copy(evaluationCounter = it.evaluationCounter + 1L) }
            followerController.snoozeAlarm(minutes = clampedMinutes, reason = snoozedReason)
        }
    }

    /**
     * Triggers a forced high-priority test alarm notification via [GlucoseFollowerController],
     * even when no live glucose readings are present.
     */
    fun triggerTestAlarm(reason: AlarmReason = AlarmReason.URGENT_LOW) {
        viewModelScope.launch {
            followerController.triggerTestAlarm(reason)
        }
    }

    /**
     * Updates one or more alarm threshold or configuration fields in DataStore.
     * Unspecified (`null`) parameters preserve their current persisted values.
     */
    fun updateThresholds(
        highThreshold: Int? = null,
        lowThreshold: Int? = null,
        urgentLowThreshold: Int? = null,
        noDataTimeoutMinutes: Int? = null,
        enabled: Boolean? = null,
    ) {
        viewModelScope.launch {
            val current = alarmPreferences.alarmRule.first()
            val updated = sanitizeRule(
                current.copy(
                    highThreshold = highThreshold ?: current.highThreshold,
                    lowThreshold = lowThreshold ?: current.lowThreshold,
                    urgentLowThreshold = urgentLowThreshold ?: current.urgentLowThreshold,
                    noDataTimeoutMinutes = noDataTimeoutMinutes ?: current.noDataTimeoutMinutes,
                    enabled = enabled ?: current.enabled,
                ),
            )
            alarmPreferences.setAlarmRule(updated)
        }
    }

    /** Replaces the persisted [AlarmRule] after validating threshold bounds. */
    fun updateRule(rule: AlarmRule) {
        viewModelScope.launch {
            alarmPreferences.setAlarmRule(sanitizeRule(rule))
        }
    }

    private fun mapRefreshFailure(failure: GlucoseRefreshResult.RequestFailed): GlucoseError {
        if (!credentialStore.hasCredentials()) {
            return GlucoseError.CredentialsMissing
        }
        return when (failure.reason) {
            GlucoseRefreshFailureReason.AUTHENTICATION_FAILED -> {
                if (failure.message.contains("not configured", ignoreCase = true)) {
                    GlucoseError.CredentialsMissing
                } else {
                    GlucoseError.AuthenticationFailed(failure.message)
                }
            }

            GlucoseRefreshFailureReason.NETWORK_TIMEOUT,
            GlucoseRefreshFailureReason.NETWORK_ERROR,
            GlucoseRefreshFailureReason.SESSION_EXPIRED,
            GlucoseRefreshFailureReason.SERVER_ERROR,
            GlucoseRefreshFailureReason.PARSE_ERROR,
            GlucoseRefreshFailureReason.UNKNOWN,
            -> GlucoseError.ShareUnreachable(failure.message)
        }
    }

    private fun sanitizeRule(rule: AlarmRule): AlarmRule {
        val low = rule.lowThreshold.coerceAtLeast(1)
        val urgentLow = rule.urgentLowThreshold.coerceIn(1, low)
        val high = rule.highThreshold.coerceAtLeast(low + 1)
        val timeout = rule.noDataTimeoutMinutes.coerceAtLeast(1)
        return rule.copy(
            highThreshold = high,
            lowThreshold = low,
            urgentLowThreshold = urgentLow,
            noDataTimeoutMinutes = timeout,
        )
    }

    companion object {
        const val DEFAULT_HISTORY_HOURS = 6
        const val DEFAULT_SNOOZE_MINUTES = 15

        private const val STOP_TIMEOUT_MILLIS = 5_000L
        private val EVALUATION_TICK_INTERVAL = 30.seconds
        private const val MILLIS_PER_MINUTE = 60_000L

        private fun defaultEvaluationTicker(): Flow<Unit> = flow {
            emit(Unit)
            while (true) {
                delay(EVALUATION_TICK_INTERVAL)
                emit(Unit)
            }
        }
    }
}
