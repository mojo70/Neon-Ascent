package com.neon.ascent.feature.glucose.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.neon.ascent.core.data.glucose.DexcomCredentialStore
import com.neon.ascent.core.data.glucose.GlucoseAccountCredentialStore
import com.neon.ascent.core.data.glucose.InMemoryGlucoseAccountCredentialStore
import com.neon.ascent.core.data.glucose.NightscoutApiException
import com.neon.ascent.core.data.glucose.NightscoutConfig
import com.neon.ascent.core.data.glucose.NightscoutCredentialStore
import com.neon.ascent.core.data.glucose.NightscoutSource
import com.neon.ascent.core.domain.alarm.AlarmEngine
import com.neon.ascent.core.domain.alarm.AlarmReason
import com.neon.ascent.core.domain.alarm.AlarmRule
import com.neon.ascent.core.domain.alarm.AlarmState
import com.neon.ascent.core.domain.glucose.GlucoseAccount
import com.neon.ascent.core.domain.glucose.GlucoseAccountCredentialStatus
import com.neon.ascent.core.domain.glucose.GlucoseAccountRepository
import com.neon.ascent.core.domain.glucose.GlucoseAccountValidationException
import com.neon.ascent.core.domain.glucose.GlucoseAlarmPreferences
import com.neon.ascent.core.domain.glucose.GlucoseAlarmSnoozeStore
import com.neon.ascent.core.domain.glucose.GlucoseAlarmSounds
import com.neon.ascent.core.domain.glucose.GlucoseDataSource
import com.neon.ascent.core.domain.glucose.GlucoseFollowerController
import com.neon.ascent.core.domain.glucose.GlucoseReading
import com.neon.ascent.core.domain.glucose.GlucoseRefreshFailureReason
import com.neon.ascent.core.domain.glucose.GlucoseRefreshResult
import com.neon.ascent.core.domain.glucose.GlucoseRepository
import com.neon.ascent.core.domain.glucose.GlucoseSubject
import com.neon.ascent.core.domain.glucose.GlucoseSubjectType
import com.neon.ascent.core.domain.glucose.GlucoseSystemHealth
import com.neon.ascent.core.domain.glucose.NightscoutFallbackFailureReason
import com.neon.ascent.core.domain.glucose.NightscoutFallbackPreferences
import com.neon.ascent.core.domain.glucose.NightscoutFallbackSettings
import com.neon.ascent.core.domain.glucose.NightscoutFallbackStatus
import com.neon.ascent.core.domain.glucose.ShareCredentials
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
    private val accountRepository: GlucoseAccountRepository = NoOpGlucoseAccountRepository,
    private val accountCredentialStore: GlucoseAccountCredentialStore = InMemoryGlucoseAccountCredentialStore(),
    private val snoozeStore: GlucoseAlarmSnoozeStore = NoOpGlucoseAlarmSnoozeStore,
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
        accountRepository: GlucoseAccountRepository,
        accountCredentialStore: GlucoseAccountCredentialStore,
        snoozeStore: GlucoseAlarmSnoozeStore,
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
        accountRepository = accountRepository,
        accountCredentialStore = accountCredentialStore,
        snoozeStore = snoozeStore,
    )

    private data class SyncState(
        val isRefreshing: Boolean = false,
        val syncErrorsBySubjectId: Map<String, GlucoseError> = emptyMap(),
        val lastSyncMillisBySubjectId: Map<String, Long> = emptyMap(),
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
        val snoozedAlarmsBySubjectId: Map<String, AlarmState.Snoozed>,
    )

    private data class AccountsUiAuxiliary(
        val accounts: List<GlucoseAccountItemUi> = emptyList(),
        val mutationError: String? = null,
        val nightscoutTestState: NightscoutConnectionState = NightscoutConnectionState.Idle,
    )

    private data class AuxiliaryState(
        val sync: SyncState,
        val lastSuccessfulPoll: Long?,
        val activeSource: GlucoseDataSource?,
        val nightscout: NightscoutUiAuxiliary,
        val subject: SubjectUiAuxiliary,
        val settings: SettingsUiAuxiliary,
        val accounts: AccountsUiAuxiliary,
    )

    private val alarmStateMutex = Mutex()
    private val alarmStatesBySubjectId = mutableMapOf<String, AlarmState>()
    private val syncState = MutableStateFlow(SyncState())
    private val systemHealthState = MutableStateFlow(GlucoseSystemHealth())
    private val nightscoutConnectionState =
        MutableStateFlow<NightscoutConnectionState>(NightscoutConnectionState.Idle)
    private var nightscoutTestJob: Job? = null
    private val accountCredentialVersion = MutableStateFlow(0L)
    private val accountMutationErrorState = MutableStateFlow<String?>(null)
    private val accountNightscoutTestState =
        MutableStateFlow<NightscoutConnectionState>(NightscoutConnectionState.Idle)
    private var accountNightscoutTestJob: Job? = null
    private var hasExplicitSubjectSelection: Boolean = false

    init {
        refreshSystemHealth()
        viewModelScope.launch {
            accountRepository.ensureMigratedFromLegacySingleAccount()
            val primary = GlucoseAccount.selectPrimary(accountRepository.getAccounts())
            if (!hasExplicitSubjectSelection && primary != null) {
                val current = glucoseRepository.observeActiveSubject().first()
                if (current.id != primary.subjectId) {
                    glucoseRepository.setActiveSubject(primary.toGlucoseSubject())
                }
            }
        }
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
        snoozeStore.observeSnoozedAlarms(),
    ) { snoozeMinutes, alarmSounds, pollingIntervalSeconds, systemHealth, snoozedAlarms ->
        SettingsUiAuxiliary(
            snoozeMinutes = snoozeMinutes,
            alarmSounds = alarmSounds,
            pollingIntervalSeconds = pollingIntervalSeconds,
            systemHealth = systemHealth,
            snoozedAlarmsBySubjectId = snoozedAlarms,
        )
    }

    private val accountsAuxiliaryFlow: Flow<AccountsUiAuxiliary> = combine(
        accountRepository.observeAccounts(),
        glucoseRepository.accountPollStates,
        accountCredentialVersion,
        accountMutationErrorState,
        accountNightscoutTestState,
    ) { accounts, pollStates, _, mutationError, nsTestState ->
        val items = accounts.map { account ->
            val credStatus = accountRepository.getCredentialStatus(account.id)
            val pollState = pollStates[account.id]
            GlucoseAccountItemUi(
                account = account,
                hasShareCredentials = credStatus.hasShareCredentials,
                shareUsername = credStatus.shareUsername,
                hasNightscoutSecret = credStatus.hasNightscoutSecret,
                lastSuccessfulPollMillis = pollState?.lastSuccessfulPollMillis,
                activeSource = pollState?.activeSource,
                nightscoutFallbackStatus = pollState?.fallbackStatus ?: NightscoutFallbackStatus.Idle,
            )
        }
        AccountsUiAuxiliary(
            accounts = items,
            mutationError = mutationError,
            nightscoutTestState = nsTestState,
        )
    }

    private val subjectAndSettingsFlow: Flow<Triple<SubjectUiAuxiliary, SettingsUiAuxiliary, AccountsUiAuxiliary>> =
        combine(subjectAuxiliaryFlow, settingsAuxiliaryFlow, accountsAuxiliaryFlow) { subjectAux, settingsAux, accountsAux ->
            Triple(subjectAux, settingsAux, accountsAux)
        }

    private val auxiliaryFlow: Flow<AuxiliaryState> = combine(
        syncState,
        glucoseRepository.lastSuccessfulPoll,
        glucoseRepository.activeSource,
        nightscoutAuxiliaryFlow,
        subjectAndSettingsFlow,
    ) { sync, lastPoll, activeSource, nsAux, (subjectAux, settingsAux, accountsAux) ->
        AuxiliaryState(
            sync = sync,
            lastSuccessfulPoll = lastPoll,
            activeSource = activeSource,
            nightscout = nsAux,
            subject = subjectAux,
            settings = settingsAux,
            accounts = accountsAux,
        )
    }

    val uiState: StateFlow<GlucoseUiState> = combine(
        readingsFlow,
        followerController.isFollowing,
        alarmPreferences.alarmRule,
        evaluationTicker,
        auxiliaryFlow,
    ) { (latest, history), isFollowing, rule, _, aux ->
        val activeSubjectId = aux.subject.activeSubject.id
        val activeAccountItem = aux.accounts.accounts.firstOrNull {
            it.account.subjectId == activeSubjectId
        }
        val effectiveRule = activeAccountItem?.account?.thresholds ?: rule
        val effectiveIsFollowing = isFollowing && (activeAccountItem?.account?.enabled ?: true)

        val now = nowMillis()
        val persistedSnooze = aux.settings.snoozedAlarmsBySubjectId[activeSubjectId]
            ?.takeIf { it.until > now }
        val decision = alarmStateMutex.withLock {
            val localState = alarmStatesBySubjectId[activeSubjectId] ?: AlarmState.Idle
            val seedState = when {
                persistedSnooze == null -> localState
                localState is AlarmState.Snoozed && localState.until >= persistedSnooze.until -> localState
                else -> persistedSnooze
            }
            val evaluated = alarmEngine.evaluate(
                latest = latest,
                history = history,
                rule = effectiveRule,
                currentState = seedState,
                now = now,
            )
            alarmStatesBySubjectId[activeSubjectId] = evaluated.state
            evaluated
        }

        val legacyHasCredentials = credentialStore.hasCredentials()
        val hasCredentials = if (activeAccountItem != null) {
            activeAccountItem.hasShareCredentials || activeAccountItem.account.nightscout.isActive
        } else {
            legacyHasCredentials
        }
        val activeSyncError = aux.sync.syncErrorsBySubjectId[activeSubjectId]
        val effectiveError = if (!hasCredentials) {
            GlucoseError.CredentialsMissing
        } else {
            activeSyncError
        }

        val effectiveLastSuccessfulPoll = if (activeAccountItem != null) {
            listOfNotNull(
                aux.sync.lastSyncMillisBySubjectId[activeSubjectId],
                activeAccountItem.lastSuccessfulPollMillis,
            ).maxOrNull()
        } else {
            listOfNotNull(
                aux.sync.lastSyncMillisBySubjectId[activeSubjectId],
                aux.lastSuccessfulPoll,
            ).maxOrNull()
        }

        val lastUpdated = listOfNotNull(
            effectiveLastSuccessfulPoll,
            latest?.timestamp,
        ).maxOrNull()

        val timeoutMillis = effectiveRule.noDataTimeoutMinutes.coerceAtLeast(1) * MILLIS_PER_MINUTE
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

        val mergedSubjects = buildList {
            val byId = LinkedHashMap<String, GlucoseSubject>()
            aux.subject.knownSubjects.forEach { byId[it.id] = it }
            aux.accounts.accounts.forEach { item ->
                val subj = item.account.toGlucoseSubject()
                byId[subj.id] = subj
            }
            byId.putIfAbsent(aux.subject.activeSubject.id, aux.subject.activeSubject)
            addAll(byId.values.sortedWith(GlucoseSubject.Comparator))
        }

        GlucoseUiState(
            latest = latest,
            history = history,
            alarmDecision = decision,
            isFollowing = effectiveIsFollowing,
            rule = effectiveRule,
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
            configuredUsername = activeAccountItem?.shareUsername
                ?: if (legacyHasCredentials) credentialStore.getUsername() else null,
            reliabilityStatus = reliabilityStatus,
            nightscoutSettings = nsAux.settings,
            hasNightscoutSecret = hasNightscoutSecret,
            nightscoutConnectionState = effectiveNightscoutConnectionState,
            nightscoutTokenReentryNeeded = nightscoutTokenReentryNeeded,
            activeSource = activeAccountItem?.activeSource ?: aux.activeSource ?: latest?.source,
            activeSubject = aux.subject.activeSubject,
            knownSubjects = mergedSubjects,
            accounts = aux.accounts.accounts,
            accountMutationError = aux.accounts.mutationError,
            accountNightscoutTestState = aux.accounts.nightscoutTestState,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = GlucoseUiState(isLoading = true),
    )

    /** Enables persistent glucose monitoring and starts the background follower service. */
    fun startFollowing() {
        viewModelScope.launch {
            val accounts = accountRepository.getAccounts()
            val activeSubjectId = glucoseRepository.observeActiveSubject().first().id
            if (accounts.isNotEmpty()) {
                val hasStartableAccount = accounts.any { account ->
                    account.enabled && (
                        accountRepository.getCredentialStatus(account.id).hasShareCredentials ||
                            account.nightscout.isActive
                        )
                }
                if (!hasStartableAccount) {
                    syncState.update { state ->
                        state.copy(
                            syncErrorsBySubjectId = state.syncErrorsBySubjectId +
                                (activeSubjectId to GlucoseError.CredentialsMissing),
                            evaluationCounter = state.evaluationCounter + 1L,
                        )
                    }
                    return@launch
                }
            } else if (!credentialStore.hasCredentials()) {
                syncState.update { state ->
                    state.copy(
                        syncErrorsBySubjectId = state.syncErrorsBySubjectId +
                            (activeSubjectId to GlucoseError.CredentialsMissing),
                        evaluationCounter = state.evaluationCounter + 1L,
                    )
                }
                return@launch
            }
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
            val activeSubjectId = glucoseRepository.observeActiveSubject().first().id
            val accounts = accountRepository.getAccounts()

            if (accounts.isNotEmpty()) {
                val activeAccount = accounts.firstOrNull { it.subjectId == activeSubjectId }
                if (activeAccount != null) {
                    val canPollActive =
                        accountRepository.getCredentialStatus(activeAccount.id).hasShareCredentials ||
                            activeAccount.nightscout.isActive
                    if (!canPollActive) {
                        syncState.update { state ->
                            state.copy(
                                isRefreshing = false,
                                syncErrorsBySubjectId = state.syncErrorsBySubjectId +
                                    (activeSubjectId to GlucoseError.CredentialsMissing),
                                evaluationCounter = state.evaluationCounter + 1L,
                            )
                        }
                        return@launch
                    }
                }

                syncState.update { state ->
                    state.copy(
                        isRefreshing = true,
                        syncErrorsBySubjectId = state.syncErrorsBySubjectId - activeSubjectId,
                    )
                }

                val resultsByAccountId = glucoseRepository.refreshAllEnabledAccounts()
                val activeResult = when {
                    activeAccount == null -> null
                    activeAccount.id in resultsByAccountId -> resultsByAccountId[activeAccount.id]
                    else -> glucoseRepository.refreshAccount(activeAccount)
                }

                if (activeResult != null) {
                    applyRefreshResult(
                        subjectId = activeSubjectId,
                        result = activeResult,
                        hasConfiguredCredentials = true,
                    )
                } else {
                    syncState.update { state ->
                        state.copy(
                            isRefreshing = false,
                            evaluationCounter = state.evaluationCounter + 1L,
                        )
                    }
                }
                return@launch
            }

            if (!credentialStore.hasCredentials()) {
                syncState.update { state ->
                    state.copy(
                        isRefreshing = false,
                        syncErrorsBySubjectId = state.syncErrorsBySubjectId +
                            (activeSubjectId to GlucoseError.CredentialsMissing),
                        evaluationCounter = state.evaluationCounter + 1L,
                    )
                }
                return@launch
            }

            syncState.update { state ->
                state.copy(
                    isRefreshing = true,
                    syncErrorsBySubjectId = state.syncErrorsBySubjectId - activeSubjectId,
                )
            }

            applyRefreshResult(
                subjectId = activeSubjectId,
                result = glucoseRepository.refresh(),
                hasConfiguredCredentials = credentialStore.hasCredentials(),
            )
        }
    }

    private fun applyRefreshResult(
        subjectId: String,
        result: GlucoseRefreshResult,
        hasConfiguredCredentials: Boolean,
    ) {
        when (result) {
            is GlucoseRefreshResult.NewData -> {
                syncState.update { state ->
                    state.copy(
                        isRefreshing = false,
                        syncErrorsBySubjectId = state.syncErrorsBySubjectId - subjectId,
                        lastSyncMillisBySubjectId = state.lastSyncMillisBySubjectId +
                            (subjectId to result.polledAtMillis),
                        evaluationCounter = state.evaluationCounter + 1L,
                    )
                }
            }

            is GlucoseRefreshResult.NoNewData -> {
                syncState.update { state ->
                    state.copy(
                        isRefreshing = false,
                        syncErrorsBySubjectId = state.syncErrorsBySubjectId - subjectId,
                        lastSyncMillisBySubjectId = state.lastSyncMillisBySubjectId +
                            (subjectId to result.polledAtMillis),
                        evaluationCounter = state.evaluationCounter + 1L,
                    )
                }
            }

            is GlucoseRefreshResult.RequestFailed -> {
                syncState.update { state ->
                    state.copy(
                        isRefreshing = false,
                        syncErrorsBySubjectId = state.syncErrorsBySubjectId +
                            (subjectId to mapRefreshFailure(result, hasConfiguredCredentials)),
                        evaluationCounter = state.evaluationCounter + 1L,
                    )
                }
            }
        }
    }

    /** Saves Dexcom Share publisher credentials securely and immediately triggers a sync. */
    fun saveCredentials(username: String, password: String) {
        val cleanUser = username.trim()
        if (cleanUser.isBlank() || password.isBlank()) return

        credentialStore.save(cleanUser, password)
        val activeSubjectId = uiState.value.activeSubject.id
        syncState.update { state ->
            state.copy(
                syncErrorsBySubjectId = state.syncErrorsBySubjectId - activeSubjectId,
                evaluationCounter = state.evaluationCounter + 1L,
            )
        }
        refresh()
    }

    /** Clears stored Dexcom Share credentials and stops background following if active. */
    fun clearCredentials() {
        credentialStore.clear()
        viewModelScope.launch {
            val activeSubjectId = glucoseRepository.observeActiveSubject().first().id
            followerController.stopFollowing()
            syncState.update { state ->
                state.copy(
                    isRefreshing = false,
                    syncErrorsBySubjectId = state.syncErrorsBySubjectId +
                        (activeSubjectId to GlucoseError.CredentialsMissing),
                    evaluationCounter = state.evaluationCounter + 1L,
                )
            }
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

    /** Clears transient sync error banners for the active subject. */
    fun dismissError() {
        val activeSubjectId = uiState.value.activeSubject.id
        syncState.update { state ->
            state.copy(syncErrorsBySubjectId = state.syncErrorsBySubjectId - activeSubjectId)
        }
    }

    /**
     * Snoozes the currently active (or already snoozed) alarm for the active subject for
     * [minutes] minutes, persists the per-subject snooze for Brief/DECK consistency, and
     * forwards the account-scoped snooze request to the background follower service.
     */
    fun snooze(minutes: Int = DEFAULT_SNOOZE_MINUTES) {
        val clampedMinutes = minutes.coerceAtLeast(1)
        viewModelScope.launch {
            val activeSubjectId = glucoseRepository.observeActiveSubject().first().id
            val activeAccountId = accountRepository.getAccounts()
                .firstOrNull { it.subjectId == activeSubjectId }
                ?.id

            val snoozedState = alarmStateMutex.withLock {
                val reason = when (val state = alarmStatesBySubjectId[activeSubjectId] ?: AlarmState.Idle) {
                    is AlarmState.Active -> state.reason
                    is AlarmState.Snoozed -> state.previousReason
                    AlarmState.Idle -> null
                } ?: return@withLock null

                val until = nowMillis() + (clampedMinutes * MILLIS_PER_MINUTE)
                AlarmState.Snoozed(
                    until = until,
                    previousReason = reason,
                ).also { alarmStatesBySubjectId[activeSubjectId] = it }
            } ?: return@launch

            snoozeStore.recordSnooze(activeSubjectId, snoozedState)
            syncState.update { it.copy(evaluationCounter = it.evaluationCounter + 1L) }
            followerController.snoozeAlarm(
                minutes = clampedMinutes,
                reason = snoozedState.previousReason,
                accountId = activeAccountId,
            )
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
        hasExplicitSubjectSelection = true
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
        hasExplicitSubjectSelection = true
        viewModelScope.launch {
            val subject = GlucoseSubject.other(displayName = cleanName, id = existingSubjectId)
            glucoseRepository.setActiveSubject(subject)
        }
    }

    /** Switches active glucose monitoring to a previously recorded [GlucoseSubject]. */
    fun selectSubject(subject: GlucoseSubject) {
        hasExplicitSubjectSelection = true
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

    /**
     * Creates or updates a [GlucoseAccount] with its subject binding, per-account alarm thresholds,
     * optional encrypted Dexcom Share credentials, and optional per-account Nightscout fallback.
     */
    fun saveGlucoseAccount(
        accountId: String?,
        subject: GlucoseSubjectType,
        displayName: String?,
        enabled: Boolean,
        shareUsername: String?,
        sharePassword: String?,
        clearShareCredentials: Boolean = false,
        thresholds: AlarmRule,
        nightscoutSettings: NightscoutFallbackSettings,
        nightscoutSecret: String?,
        clearNightscoutSecret: Boolean = false,
        onSuccess: () -> Unit = {},
    ) {
        val cleanName = displayName?.trim().orEmpty()
        if (subject == GlucoseSubjectType.OTHER && cleanName.isBlank()) {
            accountMutationErrorState.value = "Display name is required for someone else."
            return
        }

        val cleanNsUrl = nightscoutSettings.baseUrl.trim()
        if (cleanNsUrl.isNotBlank()) {
            val urlError = NightscoutSource.validateBaseUrl(cleanNsUrl)
            if (urlError != null) {
                accountMutationErrorState.value = urlError
                return
            }
        }

        val cleanUsername = shareUsername?.trim().orEmpty()
        val rawPassword = sharePassword.orEmpty()
        if (cleanUsername.isBlank() != rawPassword.isBlank()) {
            if (!clearShareCredentials && (cleanUsername.isNotBlank() || rawPassword.isNotBlank())) {
                accountMutationErrorState.value =
                    "Enter both Share username and password, or leave both blank to keep existing credentials."
                return
            }
        }

        val shareCredentials = if (!clearShareCredentials && cleanUsername.isNotBlank() && rawPassword.isNotBlank()) {
            ShareCredentials(username = cleanUsername, password = rawPassword)
        } else {
            null
        }

        viewModelScope.launch {
            val existing = accountId?.let { accountRepository.getAccount(it) }
            val resolvedId = existing?.id ?: if (subject == GlucoseSubjectType.SELF) {
                GlucoseSubject.SELF_SUBJECT_ID
            } else {
                GlucoseAccount.generateAccountId()
            }

            val normalizedThresholds = sanitizeRule(thresholds)
            val normalizedNightscout = GlucoseAccount.normalizeNightscout(nightscoutSettings)
            val candidate = if (subject == GlucoseSubjectType.SELF) {
                GlucoseAccount.self(
                    id = resolvedId,
                    enabled = enabled,
                    thresholds = normalizedThresholds,
                    nightscout = normalizedNightscout,
                    shareCredentialsReentryPending = existing?.shareCredentialsReentryPending ?: false,
                    nightscoutTokenReentryPending = existing?.nightscoutTokenReentryPending ?: false,
                    createdAt = existing?.createdAt ?: nowMillis(),
                )
            } else {
                GlucoseAccount.other(
                    displayName = cleanName,
                    id = resolvedId,
                    subjectId = existing?.takeIf { !it.isSelf }?.subjectId,
                    enabled = enabled,
                    thresholds = normalizedThresholds,
                    nightscout = normalizedNightscout,
                    shareCredentialsReentryPending = existing?.shareCredentialsReentryPending ?: false,
                    nightscoutTokenReentryPending = existing?.nightscoutTokenReentryPending ?: false,
                    createdAt = existing?.createdAt ?: nowMillis(),
                )
            }

            val nsSecretArg = when {
                clearNightscoutSecret || !normalizedNightscout.isConfigured -> ""
                !nightscoutSecret.isNullOrBlank() -> nightscoutSecret.trim()
                else -> null
            }

            val result = accountRepository.saveAccount(
                account = candidate,
                shareCredentials = shareCredentials,
                nightscoutSecret = nsSecretArg,
            )

            result.fold(
                onSuccess = { saved ->
                    if (clearShareCredentials) {
                        accountRepository.clearShareCredentials(saved.id)
                    }
                    glucoseRepository.clearFallbackStatusForAccount(saved.id)
                    accountMutationErrorState.value = null
                    accountNightscoutTestState.value = NightscoutConnectionState.Idle
                    accountCredentialVersion.update { it + 1L }

                    val allAccounts = accountRepository.getAccounts()
                    if (allAccounts.size == 1 || existing?.subjectId == glucoseRepository.observeActiveSubject().first().id) {
                        glucoseRepository.setActiveSubject(saved.toGlucoseSubject())
                    }

                    onSuccess()

                    if (saved.enabled && accountRepository.getCredentialStatus(saved.id).hasShareCredentials) {
                        glucoseRepository.refreshAccount(saved)
                    }
                },
                onFailure = { err ->
                    accountMutationErrorState.value = when (err) {
                        is GlucoseAccountValidationException.DuplicateSelfAccount ->
                            "Only one SELF (You) account can be configured."
                        is GlucoseAccountValidationException.BlankOtherDisplayName ->
                            "Display name is required for someone else."
                        is GlucoseAccountValidationException.MaxAccountsReached ->
                            "Maximum of ${err.limit} Share accounts reached."
                        else -> err.message ?: "Unable to save Share account."
                    }
                },
            )
        }
    }

    /** Enables or disables independent polling for a configured [GlucoseAccount]. */
    fun setGlucoseAccountEnabled(accountId: String, enabled: Boolean) {
        viewModelScope.launch {
            val result = accountRepository.setAccountEnabled(accountId, enabled)
            result.onFailure { err ->
                accountMutationErrorState.value = err.message ?: "Unable to update account state."
            }
        }
    }

    /** Deletes a configured [GlucoseAccount] and wipes its encrypted Share & Nightscout credentials. */
    fun deleteGlucoseAccount(accountId: String) {
        viewModelScope.launch {
            val existing = accountRepository.getAccount(accountId)
            accountRepository.deleteAccount(accountId)
            glucoseRepository.clearFallbackStatusForAccount(accountId)
            if (existing != null) {
                alarmStateMutex.withLock {
                    alarmStatesBySubjectId.remove(existing.subjectId)
                }
                snoozeStore.clearSnooze(existing.subjectId)
                syncState.update { state ->
                    state.copy(
                        syncErrorsBySubjectId = state.syncErrorsBySubjectId - existing.subjectId,
                        lastSyncMillisBySubjectId = state.lastSyncMillisBySubjectId - existing.subjectId,
                    )
                }
            }
            accountMutationErrorState.value = null
            accountCredentialVersion.update { it + 1L }

            val activeSubject = glucoseRepository.observeActiveSubject().first()
            if (existing != null && activeSubject.id == existing.subjectId) {
                val nextPrimary = accountRepository.getPrimaryAccount()
                glucoseRepository.setActiveSubject(
                    nextPrimary?.toGlucoseSubject() ?: GlucoseSubject.self()
                )
            }
        }
    }

    /** Tests a candidate per-account Nightscout URL and optional API secret/token without saving. */
    fun testAccountNightscoutConnection(
        accountId: String?,
        baseUrl: String,
        apiSecretInput: String?,
        clearSecret: Boolean = false,
    ) {
        val cleanUrl = baseUrl.trim()
        val urlError = NightscoutSource.validateBaseUrl(cleanUrl)
        if (urlError != null) {
            accountNightscoutTestState.value = NightscoutConnectionState.InvalidUrl(urlError)
            return
        }

        val effectiveSecret = when {
            clearSecret -> null
            !apiSecretInput.isNullOrBlank() -> apiSecretInput.trim()
            !accountId.isNullOrBlank() -> accountCredentialStore.getNightscoutSecret(accountId)
            else -> null
        }

        accountNightscoutTestJob?.cancel()
        accountNightscoutTestJob = viewModelScope.launch {
            accountNightscoutTestState.value = NightscoutConnectionState.Testing
            val result = nightscoutTester(
                NightscoutConfig(
                    baseUrl = cleanUrl,
                    apiSecret = effectiveSecret,
                ),
            )
            accountNightscoutTestState.value = result.fold(
                onSuccess = { readings ->
                    NightscoutConnectionState.Reachable(readingCount = readings.size)
                },
                onFailure = { error -> mapNightscoutError(error) },
            )
        }
    }

    /** Clears transient account Nightscout test status when closing or resetting the editor. */
    fun resetAccountNightscoutTestState() {
        accountNightscoutTestJob?.cancel()
        accountNightscoutTestState.value = NightscoutConnectionState.Idle
    }

    /** Dismisses any account add/edit validation error message. */
    fun dismissAccountMutationError() {
        accountMutationErrorState.value = null
    }

    private fun mapRefreshFailure(
        failure: GlucoseRefreshResult.RequestFailed,
        hasConfiguredCredentials: Boolean,
    ): GlucoseError {
        if (!hasConfiguredCredentials) {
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

        private val NoOpGlucoseAccountRepository = object : GlucoseAccountRepository {
            override fun observeAccounts(): Flow<List<GlucoseAccount>> = flowOf(emptyList())
            override suspend fun getAccounts(): List<GlucoseAccount> = emptyList()
            override suspend fun getAccount(accountId: String): GlucoseAccount? = null
            override suspend fun getAccountBySubjectId(subjectId: String): GlucoseAccount? = null
            override suspend fun getSelfAccount(): GlucoseAccount? = null
            override suspend fun getPrimaryAccount(): GlucoseAccount? = null
            override suspend fun saveAccount(
                account: GlucoseAccount,
                shareCredentials: ShareCredentials?,
                nightscoutSecret: String?,
            ): Result<GlucoseAccount> = Result.success(account)

            override suspend fun setAccountEnabled(
                accountId: String,
                enabled: Boolean,
            ): Result<GlucoseAccount> =
                Result.failure(GlucoseAccountValidationException.AccountNotFound(accountId))

            override suspend fun deleteAccount(accountId: String) = Unit
            override suspend fun replaceAllAccounts(
                accounts: List<GlucoseAccount>,
            ): Result<List<GlucoseAccount>> = Result.success(accounts)

            override fun getCredentialStatus(accountId: String): GlucoseAccountCredentialStatus =
                GlucoseAccountCredentialStatus(accountId = accountId, hasShareCredentials = false)

            override suspend fun saveShareCredentials(
                accountId: String,
                credentials: ShareCredentials,
            ) = Unit

            override suspend fun clearShareCredentials(accountId: String) = Unit
            override suspend fun saveNightscoutSecret(accountId: String, secret: String) = Unit
            override suspend fun clearNightscoutSecret(accountId: String) = Unit
        }

        private val NoOpGlucoseAlarmSnoozeStore = object : GlucoseAlarmSnoozeStore {}

        private fun defaultEvaluationTicker(): Flow<Unit> = flow {
            emit(Unit)
            while (true) {
                delay(EVALUATION_TICK_INTERVAL)
                emit(Unit)
            }
        }
    }
}
