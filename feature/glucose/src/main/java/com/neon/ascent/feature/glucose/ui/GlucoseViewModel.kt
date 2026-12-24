package com.neon.ascent.feature.glucose.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.neon.ascent.core.data.glucose.DexcomCredentialStore
import com.neon.ascent.core.data.glucose.NightscoutApiException
import com.neon.ascent.core.data.glucose.NightscoutConfig
import com.neon.ascent.core.data.glucose.NightscoutCredentialStore
import com.neon.ascent.core.data.glucose.NightscoutSource
import com.neon.ascent.core.domain.alarm.AlarmEngine
import com.neon.ascent.core.domain.alarm.AlarmReason
import com.neon.ascent.core.domain.alarm.AlarmRule
import com.neon.ascent.core.domain.alarm.AlarmState
import com.neon.ascent.core.domain.glucose.GlucoseAlarmPreferences
import com.neon.ascent.core.domain.glucose.GlucoseAlarmSounds
import com.neon.ascent.core.domain.glucose.GlucoseDataSource
import com.neon.ascent.core.domain.glucose.GlucoseFollowerController
import com.neon.ascent.core.domain.glucose.GlucoseReading
import com.neon.ascent.core.domain.glucose.GlucoseRefreshFailureReason
import com.neon.ascent.core.domain.glucose.GlucoseRefreshResult
import com.neon.ascent.core.domain.glucose.GlucoseRepository
import com.neon.ascent.core.domain.glucose.GlucoseSubject
import com.neon.ascent.core.domain.glucose.GlucoseSystemHealth
import com.neon.ascent.core.domain.glucose.NightscoutFallbackFailureReason
import com.neon.ascent.core.domain.glucose.NightscoutFallbackPreferences
import com.neon.ascent.core.domain.glucose.NightscoutFallbackSettings
import com.neon.ascent.core.domain.glucose.NightscoutFallbackStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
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
 * sync/credential status from [DexcomCredentialStore], optional Nightscout fallback configuration,
 * and [AlarmEngine] evaluation into a single [StateFlow] of [GlucoseUiState].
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
    private val nightscoutPreferences: NightscoutFallbackPreferences = NoOpNightscoutPreferences,
    private val nightscoutCredentialStore: NightscoutCredentialStore = NoOpNightscoutCredentialStore,
    private val nightscoutTester: suspend (NightscoutConfig) -> Result<List<GlucoseReading>> = {
        Result.failure(NightscoutApiException.InvalidUrlException("Nightscout tester not configured"))
    },
) : ViewModel() {

    @Inject
    constructor(
        glucoseRepository: GlucoseRepository,
        followerController: GlucoseFollowerController,
        alarmPreferences: GlucoseAlarmPreferences,
        credentialStore: DexcomCredentialStore,
        nightscoutPreferences: NightscoutFallbackPreferences,
        nightscoutCredentialStore: NightscoutCredentialStore,
        nightscoutSource: NightscoutSource,
    ) : this(
        glucoseRepository = glucoseRepository,
        followerController = followerController,
        alarmPreferences = alarmPreferences,
        credentialStore = credentialStore,
        alarmEngine = AlarmEngine(),
        historyHours = DEFAULT_HISTORY_HOURS,
        nowMillis = System::currentTimeMillis,
        evaluationTicker = defaultEvaluationTicker(),
        nightscoutPreferences = nightscoutPreferences,
        nightscoutCredentialStore = nightscoutCredentialStore,
        nightscoutTester = nightscoutSource::fetchLatest,
    )

    private data class SyncState(
        val isRefreshing: Boolean = false,
        val syncError: GlucoseError? = null,
        val lastSyncMillis: Long? = null,
        val evaluationCounter: Long = 0L,
    )

    private data class NightscoutUiAuxiliary(
        val settings: NightscoutFallbackSettings,
        val manualConnectionState: NightscoutConnectionState,
        val backgroundFallbackStatus: NightscoutFallbackStatus,
        val tokenReentryPending: Boolean,
    )

    private data class SubjectUiAuxiliary(
        val activeSubject: GlucoseSubject,
        val knownSubjects: List<GlucoseSubject>,
    )

    private data class SettingsUiAuxiliary(
        val snoozeMinutes: Int,
        val alarmSounds: GlucoseAlarmSounds,
        val pollingIntervalSeconds: Int,
        val systemHealth: GlucoseSystemHealth,
    )

    private data class AuxiliaryState(
        val sync: SyncState,
        val lastSuccessfulPoll: Long?,
        val activeSource: GlucoseDataSource?,
        val nightscout: NightscoutUiAuxiliary,
        val subject: SubjectUiAuxiliary,
        val settings: SettingsUiAuxiliary,
    )

    private val alarmStateMutex = Mutex()
    private var currentAlarmState: AlarmState = AlarmState.Idle
    private val syncState = MutableStateFlow(SyncState())
    private val systemHealthState = MutableStateFlow(GlucoseSystemHealth())
    private val nightscoutConnectionState =
        MutableStateFlow<NightscoutConnectionState>(NightscoutConnectionState.Idle)
    private var nightscoutTestJob: Job? = null

    init {
        refreshSystemHealth()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val readingsFlow: Flow<Pair<GlucoseReading?, List<GlucoseReading>>> =
        glucoseRepository.observeLatest().mapLatest { latest ->
            latest to glucoseRepository.getHistory(historyHours)
        }

    private val nightscoutAuxiliaryFlow: Flow<NightscoutUiAuxiliary> = combine(
        nightscoutPreferences.nightscoutSettings,
        nightscoutConnectionState,
        glucoseRepository.fallbackStatus,
        nightscoutPreferences.nightscoutTokenReentryPending,
    ) { nsSettings, manualState, backgroundStatus, tokenReentryPending ->
        NightscoutUiAuxiliary(
            settings = nsSettings,
            manualConnectionState = manualState,
            backgroundFallbackStatus = backgroundStatus,
            tokenReentryPending = tokenReentryPending,
        )
    }

    private val subjectAuxiliaryFlow: Flow<SubjectUiAuxiliary> = combine(
        glucoseRepository.observeActiveSubject(),
        glucoseRepository.observeSubjects(),
    ) { activeSubject, knownSubjects ->
        SubjectUiAuxiliary(
            activeSubject = activeSubject,
            knownSubjects = knownSubjects,
        )
    }

    private val settingsAuxiliaryFlow: Flow<SettingsUiAuxiliary> = combine(
        alarmPreferences.snoozeMinutes,
        alarmPreferences.alarmSounds,
        alarmPreferences.pollingIntervalSeconds,
        systemHealthState,
    ) { snoozeMinutes, alarmSounds, pollingIntervalSeconds, systemHealth ->
        SettingsUiAuxiliary(
            snoozeMinutes = snoozeMinutes,
            alarmSounds = alarmSounds,
            pollingIntervalSeconds = pollingIntervalSeconds,
            systemHealth = systemHealth,
        )
    }

    private val subjectAndSettingsFlow: Flow<Pair<SubjectUiAuxiliary, SettingsUiAuxiliary>> =
        combine(subjectAuxiliaryFlow, settingsAuxiliaryFlow) { subjectAux, settingsAux ->
            subjectAux to settingsAux
        }

    private val auxiliaryFlow: Flow<AuxiliaryState> = combine(
        syncState,
        glucoseRepository.lastSuccessfulPoll,
        glucoseRepository.activeSource,
        nightscoutAuxiliaryFlow,
        subjectAndSettingsFlow,
    ) { sync, lastPoll, activeSource, nsAux, (subjectAux, settingsAux) ->
        AuxiliaryState(
            sync = sync,
            lastSuccessfulPoll = lastPoll,
            activeSource = activeSource,
            nightscout = nsAux,
            subject = subjectAux,
            settings = settingsAux,
        )
    }

    val uiState: StateFlow<GlucoseUiState> = combine(
        readingsFlow,
        followerController.isFollowing,
        alarmPreferences.alarmRule,
        evaluationTicker,
        auxiliaryFlow,
    ) { (latest, history), isFollowing, rule, _, aux ->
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
            aux.sync.syncError
        }

        val effectiveLastSuccessfulPoll = listOfNotNull(
            aux.sync.lastSyncMillis,
            aux.lastSuccessfulPoll,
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

        val nsAux = aux.nightscout
        val hasNightscoutSecret = nightscoutCredentialStore.hasApiSecret()
        val effectiveNightscoutConnectionState = when {
            nsAux.manualConnectionState is NightscoutConnectionState.Testing ->
                nsAux.manualConnectionState
            nsAux.settings.isActive &&
                nsAux.backgroundFallbackStatus !is NightscoutFallbackStatus.Idle ->
                mapFallbackStatus(nsAux.backgroundFallbackStatus)
            else -> nsAux.manualConnectionState
        }
        val nightscoutTokenReentryNeeded =
            nsAux.tokenReentryPending && nsAux.settings.isConfigured && !hasNightscoutSecret

        GlucoseUiState(
            latest = latest,
            history = history,
            alarmDecision = decision,
            isFollowing = isFollowing,
            rule = rule,
            snoozeMinutes = aux.settings.snoozeMinutes,
            alarmSounds = aux.settings.alarmSounds,
            pollingIntervalSeconds = aux.settings.pollingIntervalSeconds,
            systemHealth = aux.settings.systemHealth,
            isLoading = false,
            isRefreshing = aux.sync.isRefreshing,
            error = effectiveError,
            lastUpdatedMillis = lastUpdated,
            lastSuccessfulPollMillis = effectiveLastSuccessfulPoll,
            hasCredentials = hasCredentials,
            configuredUsername = if (hasCredentials) credentialStore.getUsername() else null,
            reliabilityStatus = reliabilityStatus,
            nightscoutSettings = nsAux.settings,
            hasNightscoutSecret = hasNightscoutSecret,
            nightscoutConnectionState = effectiveNightscoutConnectionState,
            nightscoutTokenReentryNeeded = nightscoutTokenReentryNeeded,
            activeSource = aux.activeSource ?: latest?.source,
            activeSubject = aux.subject.activeSubject,
            knownSubjects = aux.subject.knownSubjects,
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

    /** Manually refreshes readings from Dexcom Share (with optional Nightscout fallback). */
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

    /**
     * Saves Nightscout fallback settings (URL, enable toggle, stale age threshold) and securely
     * persists or clears the optional API secret/token, then verifies site connectivity.
     */
    fun saveNightscoutSettings(
        baseUrl: String,
        apiSecretInput: String?,
        clearSecret: Boolean = false,
        enabled: Boolean,
        staleThresholdMinutes: Int = NightscoutFallbackSettings.DEFAULT_STALE_THRESHOLD_MINUTES,
    ) {
        val cleanUrl = baseUrl.trim()
        val urlError = NightscoutSource.validateBaseUrl(cleanUrl)
        if (urlError != null) {
            nightscoutConnectionState.value = NightscoutConnectionState.InvalidUrl(urlError)
            return
        }

        val effectiveSecret = when {
            clearSecret -> {
                nightscoutCredentialStore.clear()
                null
            }

            !apiSecretInput.isNullOrBlank() -> {
                val trimmedSecret = apiSecretInput.trim()
                nightscoutCredentialStore.saveApiSecret(trimmedSecret)
                trimmedSecret
            }

            else -> nightscoutCredentialStore.getApiSecret()
        }

        val clampedThreshold = staleThresholdMinutes.coerceIn(
            NightscoutFallbackSettings.MIN_STALE_THRESHOLD_MINUTES,
            NightscoutFallbackSettings.MAX_STALE_THRESHOLD_MINUTES,
        )

        glucoseRepository.clearFallbackStatus()
        viewModelScope.launch {
            nightscoutPreferences.setNightscoutSettings(
                NightscoutFallbackSettings(
                    enabled = enabled,
                    baseUrl = cleanUrl,
                    staleThresholdMinutes = clampedThreshold,
                ),
            )
            nightscoutPreferences.setNightscoutTokenReentryPending(false)
            syncState.update { it.copy(evaluationCounter = it.evaluationCounter + 1L) }
            runNightscoutConnectionTest(
                NightscoutConfig(
                    baseUrl = cleanUrl,
                    apiSecret = effectiveSecret,
                ),
            )
        }
    }

    /** Toggles Nightscout fallback on or off without altering the stored URL or API secret. */
    fun setNightscoutFallbackEnabled(enabled: Boolean) {
        viewModelScope.launch {
            val current = nightscoutPreferences.nightscoutSettings.first()
            if (enabled && !current.isConfigured) return@launch
            nightscoutPreferences.setNightscoutSettings(current.copy(enabled = enabled))
            if (!enabled) {
                glucoseRepository.clearFallbackStatus()
                nightscoutConnectionState.value = NightscoutConnectionState.Idle
            }
        }
    }

    /** Tests a candidate Nightscout URL and optional secret/token without modifying saved settings. */
    fun testNightscoutConnection(
        baseUrl: String,
        apiSecretInput: String?,
        clearSecret: Boolean = false,
    ) {
        val cleanUrl = baseUrl.trim()
        val urlError = NightscoutSource.validateBaseUrl(cleanUrl)
        if (urlError != null) {
            glucoseRepository.clearFallbackStatus()
            nightscoutConnectionState.value = NightscoutConnectionState.InvalidUrl(urlError)
            return
        }

        val effectiveSecret = when {
            clearSecret -> null
            !apiSecretInput.isNullOrBlank() -> apiSecretInput.trim()
            else -> nightscoutCredentialStore.getApiSecret()
        }

        glucoseRepository.clearFallbackStatus()
        runNightscoutConnectionTest(
            NightscoutConfig(
                baseUrl = cleanUrl,
                apiSecret = effectiveSecret,
            ),
        )
    }

    /** Re-tests the currently saved Nightscout fallback configuration. */
    fun testSavedNightscoutConnection() {
        viewModelScope.launch {
            val current = nightscoutPreferences.nightscoutSettings.first()
            if (!current.isConfigured) {
                glucoseRepository.clearFallbackStatus()
                nightscoutConnectionState.value =
                    NightscoutConnectionState.InvalidUrl("Enter a Nightscout URL first.")
                return@launch
            }
            glucoseRepository.clearFallbackStatus()
            runNightscoutConnectionTest(
                NightscoutConfig(
                    baseUrl = current.baseUrl,
                    apiSecret = nightscoutCredentialStore.getApiSecret(),
                ),
            )
        }
    }

    /** Removes stored Nightscout fallback URL, disables fallback, and wipes the encrypted secret. */
    fun clearNightscoutSettings() {
        nightscoutTestJob?.cancel()
        nightscoutCredentialStore.clear()
        glucoseRepository.clearFallbackStatus()
        nightscoutConnectionState.value = NightscoutConnectionState.Idle
        viewModelScope.launch {
            nightscoutPreferences.setNightscoutSettings(NightscoutFallbackSettings())
            nightscoutPreferences.setNightscoutTokenReentryPending(false)
            syncState.update { it.copy(evaluationCounter = it.evaluationCounter + 1L) }
        }
    }

    /** Dismisses the post-restore reminder to re-enter a Nightscout API secret/token. */
    fun dismissNightscoutTokenReentryHint() {
        viewModelScope.launch {
            nightscoutPreferences.setNightscoutTokenReentryPending(false)
        }
    }

    /** Clears transient Nightscout connection check banners. */
    fun resetNightscoutConnectionState() {
        nightscoutTestJob?.cancel()
        glucoseRepository.clearFallbackStatus()
        nightscoutConnectionState.value = NightscoutConnectionState.Idle
    }

    private fun runNightscoutConnectionTest(config: NightscoutConfig) {
        nightscoutTestJob?.cancel()
        nightscoutTestJob = viewModelScope.launch {
            nightscoutConnectionState.value = NightscoutConnectionState.Testing
            val result = nightscoutTester(config)
            nightscoutConnectionState.value = result.fold(
                onSuccess = { readings ->
                    nightscoutPreferences.setNightscoutTokenReentryPending(false)
                    NightscoutConnectionState.Reachable(readingCount = readings.size)
                },
                onFailure = { error ->
                    mapNightscoutError(error)
                },
            )
        }
    }

    private fun mapFallbackStatus(status: NightscoutFallbackStatus): NightscoutConnectionState =
        when (status) {
            NightscoutFallbackStatus.Idle -> NightscoutConnectionState.Idle
            is NightscoutFallbackStatus.Succeeded ->
                NightscoutConnectionState.Reachable(readingCount = status.readingCount)

            is NightscoutFallbackStatus.Failed -> when (status.reason) {
                NightscoutFallbackFailureReason.INVALID_URL -> NightscoutConnectionState.InvalidUrl(
                    "Nightscout URL is invalid. Tap Edit to update it.",
                )

                NightscoutFallbackFailureReason.UNAUTHORIZED -> {
                    val codeLabel = status.httpCode?.let { " (HTTP $it)" }.orEmpty()
                    NightscoutConnectionState.Unauthorized(
                        "Nightscout rejected the API secret or token$codeLabel. Verify credentials.",
                    )
                }

                NightscoutFallbackFailureReason.TIMEOUT -> NightscoutConnectionState.Unreachable(
                    "Timed out contacting Nightscout. Check URL and network connectivity.",
                )

                NightscoutFallbackFailureReason.UNREACHABLE -> NightscoutConnectionState.Unreachable(
                    "Could not reach Nightscout site. Check URL and network connection.",
                )

                NightscoutFallbackFailureReason.SERVER_ERROR -> {
                    val codeLabel = status.httpCode?.let { " HTTP $it" }.orEmpty()
                    NightscoutConnectionState.Unreachable(
                        "Nightscout returned$codeLabel. Verify the site is online.",
                    )
                }

                NightscoutFallbackFailureReason.PARSE_ERROR -> NightscoutConnectionState.Unreachable(
                    "Unexpected response from Nightscout. Verify this is a Nightscout site URL.",
                )
            }
        }

    private fun mapNightscoutError(error: Throwable): NightscoutConnectionState = when (error) {
        is NightscoutApiException.InvalidUrlException -> NightscoutConnectionState.InvalidUrl(
            error.message?.takeIf { it.isNotBlank() } ?: "Enter a valid https:// Nightscout URL.",
        )

        is NightscoutApiException.AuthenticationException -> NightscoutConnectionState.Unauthorized(
            "Nightscout rejected the API secret or token (HTTP ${error.httpCode}). Verify credentials.",
        )

        is NightscoutApiException.NetworkException -> NightscoutConnectionState.Unreachable(
            if (error.isTimeout) {
                "Timed out contacting Nightscout. Check URL and network connectivity."
            } else {
                "Could not reach Nightscout site. Check URL and network connection."
            },
        )

        is NightscoutApiException.HttpErrorException -> NightscoutConnectionState.Unreachable(
            "Nightscout returned HTTP ${error.httpCode}. Verify the site is online.",
        )

        is NightscoutApiException.ParseException -> NightscoutConnectionState.Unreachable(
            "Unexpected response from Nightscout. Verify this is a Nightscout site URL.",
        )

        else -> NightscoutConnectionState.Unreachable(
            "Could not reach Nightscout site.",
        )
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

    /** Switches active glucose monitoring to the primary app user ("You"). */
    fun selectSelfSubject() {
        viewModelScope.launch {
            glucoseRepository.setActiveSubject(GlucoseSubject.self())
        }
    }

    /**
     * Switches active glucose monitoring to an [com.neon.ascent.core.domain.glucose.GlucoseSubjectType.OTHER]
     * person with [displayName]. Passing [existingSubjectId] renames an existing tracked person
     * while preserving all of their historical readings.
     */
    fun saveOtherSubject(displayName: String, existingSubjectId: String? = null) {
        val cleanName = displayName.trim()
        if (cleanName.isBlank()) return
        viewModelScope.launch {
            val subject = GlucoseSubject.other(displayName = cleanName, id = existingSubjectId)
            glucoseRepository.setActiveSubject(subject)
        }
    }

    /** Switches active glucose monitoring to a previously recorded [GlucoseSubject]. */
    fun selectSubject(subject: GlucoseSubject) {
        viewModelScope.launch {
            glucoseRepository.setActiveSubject(subject)
        }
    }

    /** Persists the default alarm snooze duration in minutes. */
    fun updateSnoozeMinutes(minutes: Int) {
        viewModelScope.launch {
            alarmPreferences.setSnoozeMinutes(minutes.coerceAtLeast(1))
        }
    }

    /** Persists the background polling cadence in seconds and re-arms the scheduler if active. */
    fun updatePollingIntervalSeconds(seconds: Int) {
        val clamped = seconds.coerceAtLeast(GlucoseAlarmPreferences.MIN_POLLING_INTERVAL_SECONDS)
        viewModelScope.launch {
            alarmPreferences.setPollingIntervalSeconds(clamped)
            followerController.updatePollingIntervalSeconds(clamped)
        }
    }

    /** Persists the custom sound URI for Urgent Low alerts (`null` = system default) and updates its channel. */
    fun updateUrgentLowSoundUri(uri: String?) {
        val clean = uri?.trim()?.takeIf { it.isNotBlank() }
        viewModelScope.launch {
            alarmPreferences.setUrgentLowSoundUri(clean)
            followerController.updateUrgentLowSoundUri(clean)
            systemHealthState.value = followerController.inspectSystemHealth()
        }
    }

    /** Persists the custom sound URI for High / Low / No-Data alerts (`null` = system default) and updates its channel. */
    fun updateStandardAlarmSoundUri(uri: String?) {
        val clean = uri?.trim()?.takeIf { it.isNotBlank() }
        viewModelScope.launch {
            alarmPreferences.setStandardAlarmSoundUri(clean)
            followerController.updateStandardAlarmSoundUri(clean)
            systemHealthState.value = followerController.inspectSystemHealth()
        }
    }

    /** Re-checks OS battery optimization, exact alarm permission, and notification channel health. */
    fun refreshSystemHealth() {
        viewModelScope.launch {
            systemHealthState.value = followerController.inspectSystemHealth()
        }
    }

    /** Launches the Android prompt to exempt Neon Ascent from battery optimizations / Doze. */
    fun requestBatteryOptimizationExemption() {
        followerController.requestBatteryOptimizationExemption()
    }

    /** Opens Android's Alarms & Reminders permission screen for `SCHEDULE_EXACT_ALARM`. */
    fun openExactAlarmSettings() {
        followerController.openExactAlarmSettings()
    }

    /** Opens Android's system notification channel settings for the Urgent Low or Standard alarm channel. */
    fun openAlarmChannelSettings(isUrgentLow: Boolean) {
        followerController.openAlarmChannelSettings(isUrgentLow)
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

        private val NoOpNightscoutPreferences = object : NightscoutFallbackPreferences {
            override val nightscoutSettings: Flow<NightscoutFallbackSettings> =
                flowOf(NightscoutFallbackSettings())

            override suspend fun setNightscoutSettings(settings: NightscoutFallbackSettings) = Unit
        }

        private val NoOpNightscoutCredentialStore = object : NightscoutCredentialStore {
            override fun saveApiSecret(secret: String) = Unit
            override fun getApiSecret(): String? = null
            override fun clear() = Unit
        }

        private fun defaultEvaluationTicker(): Flow<Unit> = flow {
            emit(Unit)
            while (true) {
                delay(EVALUATION_TICK_INTERVAL)
                emit(Unit)
            }
        }
    }
}
