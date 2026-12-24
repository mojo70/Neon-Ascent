package com.neon.ascent.follower

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.neon.ascent.MainActivity
import com.neon.ascent.core.data.datastore.FollowerPreferencesDataStore
import com.neon.ascent.core.domain.alarm.AlarmReason
import com.neon.ascent.core.domain.alarm.AlarmRule
import com.neon.ascent.core.domain.alarm.AlarmState
import com.neon.ascent.core.domain.alarm.NotificationPriority
import com.neon.ascent.core.domain.glucose.GlucoseAccount
import com.neon.ascent.core.domain.glucose.GlucoseAccountRepository
import com.neon.ascent.core.domain.glucose.GlucoseAlarmPreferences
import com.neon.ascent.core.domain.glucose.GlucoseAlarmSounds
import com.neon.ascent.core.domain.glucose.GlucoseReading
import com.neon.ascent.core.domain.glucose.GlucoseRefreshFailureReason
import com.neon.ascent.core.domain.glucose.GlucoseRefreshResult
import com.neon.ascent.core.domain.glucose.GlucoseRepository
import com.neon.ascent.core.domain.glucose.GlucoseSubject
import com.neon.ascent.core.domain.glucose.GlucoseSubjectType
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Foreground service that keeps Dexcom Share polling alive, observes [GlucoseRepository] and
 * [GlucoseAccountRepository], evaluates readings independently per enabled account via
 * [MultiAccountFollowerCoordinator] (or legacy [FollowerNotificationCoordinator] when no accounts
 * are configured), and manages the ongoing status notification ([STATUS_NOTIFICATION_ID]) and
 * isolated per-account alarm notifications.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@AndroidEntryPoint
class FollowerService : Service() {

    @Inject
    lateinit var glucoseRepository: GlucoseRepository

    @Inject
    lateinit var glucoseAccountRepository: GlucoseAccountRepository

    @Inject
    lateinit var exactAlarmScheduler: ExactAlarmScheduler

    @Inject
    lateinit var glucoseNotificationChannels: GlucoseNotificationChannels

    @Inject
    lateinit var followerPreferencesDataStore: FollowerPreferencesDataStore

    @Inject
    lateinit var batteryOptimizationHelper: BatteryOptimizationHelper

    private val coordinator = FollowerNotificationCoordinator()
    private val multiAccountCoordinator = MultiAccountFollowerCoordinator()
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val evaluationMutex = Mutex()

    private var observeJob: Job? = null
    private var pollJob: Job? = null
    private var isMultiAccountMode: Boolean = false
    private var latestReading: GlucoseReading? = null
    private var latestSubject: GlucoseSubject = GlucoseSubject.self()
    private var latestAlarmSounds: GlucoseAlarmSounds = GlucoseAlarmSounds()
    private var latestMultiAccountInputs: List<AccountEvaluationInput> = emptyList()
    private var lastStatusNotificationSpec: StatusNotificationSpec? = null
    private var snoozesRestoredFromStore: Boolean = false
    private val persistedSnoozeSubjectIds = mutableSetOf<String>()

    private val notificationManager: NotificationManager
        get() = getSystemService(NOTIFICATION_SERVICE) as NotificationManager

    override fun onCreate() {
        super.onCreate()
        glucoseNotificationChannels.createChannels()
        promoteToForeground(
            buildStatusNotification(
                coordinator.buildStatusSpec(
                    reading = null,
                    lastSuccessfulPollMillis = currentLastSuccessfulPollMillis(),
                ),
            ),
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Re-assert foreground state in place using STATUS_NOTIFICATION_ID so startForegroundService
        // wakes are always satisfied within the platform window without creating duplicate notifications
        // or flickering multi-account status back to legacy idle text.
        val statusSpec = lastStatusNotificationSpec ?: coordinator.buildStatusSpec(
            reading = latestReading,
            lastSuccessfulPollMillis = currentLastSuccessfulPollMillis(),
            subjectLabel = notificationSubjectLabel(latestSubject),
        )
        promoteToForeground(buildStatusNotification(statusSpec))

        when (intent?.action) {
            ACTION_STOP -> {
                handleStop()
                return START_NOT_STICKY
            }

            ACTION_SNOOZE -> {
                val reasonExtra = intent.getStringExtra(EXTRA_ALARM_REASON)
                val snoozeOverrideMinutes = intent.getIntExtra(EXTRA_SNOOZE_MINUTES, -1)
                val isTestAlarm = intent.getBooleanExtra(EXTRA_IS_TEST_ALARM, false)
                val accountIdExtra = intent.getStringExtra(EXTRA_ACCOUNT_ID)
                val notificationIdExtra = intent.getIntExtra(EXTRA_NOTIFICATION_ID, -1)
                handleSnooze(
                    accountIdExtra = accountIdExtra,
                    reasonExtra = reasonExtra,
                    snoozeOverrideMinutes = snoozeOverrideMinutes,
                    isTestAlarm = isTestAlarm,
                    notificationIdExtra = notificationIdExtra,
                )
            }

            ACTION_TEST_ALARM -> {
                val reasonExtra = intent.getStringExtra(EXTRA_ALARM_REASON)
                val reason = reasonExtra?.let { raw ->
                    runCatching { AlarmReason.valueOf(raw) }.getOrNull()
                } ?: AlarmReason.URGENT_LOW
                handleTestAlarm(reason = reason)
            }

            ExactAlarmScheduler.ACTION_FOLLOWER_POLL -> {
                exactAlarmScheduler.ensureScheduled()
                ensureObserving()
                triggerPollCycle()
            }

            ACTION_START -> {
                serviceScope.launch {
                    followerPreferencesDataStore.setGlucoseFollowerEnabled(true)
                    val sounds = followerPreferencesDataStore.alarmSounds.first()
                    latestAlarmSounds = sounds
                    glucoseNotificationChannels.ensureAlarmChannels(sounds)
                    val intervalMillis = followerPreferencesDataStore.pollingIntervalSeconds.first()
                        .coerceAtLeast(GlucoseAlarmPreferences.MIN_POLLING_INTERVAL_SECONDS) * 1_000L
                    exactAlarmScheduler.start(intervalMillis = intervalMillis)
                }
                logBatteryOptimizationNoteIfRestricted()
                ensureObserving()
                triggerPollCycle()
            }

            null -> {
                // System restarted the service via START_STICKY after process death / LMK.
                // Verify persisted follower state, re-arm the exact alarm scheduler, and immediately
                // perform one poll instead of waiting for the next scheduled alarm tick.
                handleProcessRestart()
            }
        }

        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        // Re-arm the exact alarm so swiping the app out of Recents cannot interrupt Doze polling.
        if (exactAlarmScheduler.isScheduled()) {
            exactAlarmScheduler.ensureScheduled()
        }
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        Log.w(TAG, "Foreground service timeout signaled (type=$fgsType); re-arming alarm and stopping cleanly")
        if (exactAlarmScheduler.isScheduled()) {
            exactAlarmScheduler.ensureScheduled()
        }
        stopSelf(startId)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        observeJob?.cancel()
        pollJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun handleProcessRestart() {
        serviceScope.launch {
            val shouldRun = try {
                followerPreferencesDataStore.glucoseFollowerEnabled.first()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.w(TAG, "Unable to read follower flag on restart (${e.javaClass.simpleName}); assuming active")
                true
            }

            if (!shouldRun) {
                Log.d(TAG, "FollowerService restarted by system while disabled; stopping cleanly")
                exactAlarmScheduler.stop()
                stopTransientForegroundService()
                return@launch
            }

            Log.i(TAG, "FollowerService restarted (START_STICKY); re-arming scheduler and polling immediately")
            logBatteryOptimizationNoteIfRestricted()
            val sounds = followerPreferencesDataStore.alarmSounds.first()
            latestAlarmSounds = sounds
            glucoseNotificationChannels.ensureAlarmChannels(sounds)
            val intervalMillis = followerPreferencesDataStore.pollingIntervalSeconds.first()
                .coerceAtLeast(GlucoseAlarmPreferences.MIN_POLLING_INTERVAL_SECONDS) * 1_000L
            exactAlarmScheduler.start(intervalMillis = intervalMillis)
            ensureObserving()
            triggerPollCycle()
        }
    }

    private fun logBatteryOptimizationNoteIfRestricted() {
        if (::batteryOptimizationHelper.isInitialized &&
            !batteryOptimizationHelper.isIgnoringBatteryOptimizations()
        ) {
            Log.w(
                TAG,
                "Battery optimization is still enabled for Neon Ascent; Doze or OEM standby may delay " +
                    "background glucose polls until the user grants exemption",
            )
        }
    }

    private sealed interface ObservedServiceState {
        data class Legacy(
            val reading: GlucoseReading?,
            val rule: AlarmRule,
            val sounds: GlucoseAlarmSounds,
            val subject: GlucoseSubject,
        ) : ObservedServiceState

        data class MultiAccount(
            val inputs: List<AccountEvaluationInput>,
            val sounds: GlucoseAlarmSounds,
        ) : ObservedServiceState
    }

    private fun ensureObserving() {
        if (observeJob?.isActive == true) return

        observeJob = serviceScope.launch {
            glucoseAccountRepository.observeAccounts()
                .flatMapLatest { accounts ->
                    if (accounts.isEmpty()) {
                        observeLegacySingleAccountFlow()
                    } else {
                        observeMultiAccountFlow(accounts)
                    }
                }
                .collect { observed ->
                    val persistedSnoozes = readPersistedSnoozesIfNeeded()
                    evaluationMutex.withLock {
                        when (observed) {
                            is ObservedServiceState.Legacy -> {
                                isMultiAccountMode = false
                                latestReading = observed.reading
                                latestSubject = observed.subject
                                latestAlarmSounds = observed.sounds
                                hydrateLegacySnoozeLocked(observed.subject.id, persistedSnoozes)
                                glucoseNotificationChannels.ensureAlarmChannels(observed.sounds)
                                evaluateAndActLocked(
                                    reading = observed.reading,
                                    rule = observed.rule,
                                    sounds = observed.sounds,
                                    subject = observed.subject,
                                )
                            }

                            is ObservedServiceState.MultiAccount -> {
                                isMultiAccountMode = true
                                latestMultiAccountInputs = observed.inputs
                                latestAlarmSounds = observed.sounds
                                val primaryInput = selectPrimaryInput(observed.inputs)
                                latestReading = primaryInput?.reading
                                latestSubject = primaryInput?.account?.toGlucoseSubject()
                                    ?: GlucoseSubject.self()
                                hydrateMultiAccountSnoozesLocked(
                                    accounts = observed.inputs.map { it.account },
                                    persistedSnoozes = persistedSnoozes,
                                )
                                glucoseNotificationChannels.ensureAlarmChannels(observed.sounds)
                                evaluateMultiAccountAndActLocked(
                                    inputs = observed.inputs,
                                    sounds = observed.sounds,
                                )
                            }
                        }
                    }
                }
        }
    }

    private fun observeLegacySingleAccountFlow(): Flow<ObservedServiceState.Legacy> =
        combine(
            glucoseRepository.observeLatest(),
            followerPreferencesDataStore.alarmRule,
            followerPreferencesDataStore.alarmSounds,
            glucoseRepository.observeActiveSubject(),
        ) { reading, rule, sounds, subject ->
            ObservedServiceState.Legacy(
                reading = reading,
                rule = rule,
                sounds = sounds,
                subject = subject,
            )
        }

    private fun observeMultiAccountFlow(
        accounts: List<GlucoseAccount>,
    ): Flow<ObservedServiceState.MultiAccount> {
        val enabledAccounts = accounts
            .filter { it.enabled }
            .sortedWith(GlucoseAccount.Comparator)

        val readingsByAccountFlow: Flow<Map<String, GlucoseReading?>> =
            if (enabledAccounts.isEmpty()) {
                flowOf(emptyMap())
            } else {
                combine(
                    enabledAccounts.map { account ->
                        glucoseRepository.observeLatestForSubject(account.subjectId)
                            .map { reading -> account.id to reading }
                    },
                ) { pairs -> pairs.toMap() }
            }

        return combine(
            readingsByAccountFlow,
            glucoseRepository.accountPollStates,
            followerPreferencesDataStore.alarmSounds,
        ) { readingsByAccount, pollStates, sounds ->
            val inputs = enabledAccounts.map { account ->
                val pollState = pollStates[account.id]
                AccountEvaluationInput(
                    account = account,
                    reading = readingsByAccount[account.id],
                    lastSuccessfulPollMillis = pollState?.lastSuccessfulPollMillis,
                    pollResult = pollState?.lastRefreshResult,
                )
            }
            ObservedServiceState.MultiAccount(
                inputs = inputs,
                sounds = sounds,
            )
        }
    }

    private fun triggerPollCycle() {
        if (pollJob?.isActive == true) return

        pollJob = serviceScope.launch {
            try {
                glucoseAccountRepository.ensureMigratedFromLegacySingleAccount()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.w(TAG, "Legacy account migration check failed (${e.javaClass.simpleName})")
            }

            val accounts = try {
                glucoseAccountRepository.getAccounts()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.w(TAG, "Unable to read glucose accounts (${e.javaClass.simpleName})")
                emptyList()
            }

            if (accounts.isNotEmpty()) {
                runMultiAccountPollCycle(accounts)
            } else {
                runLegacySingleAccountPollCycle()
            }
        }
    }

    private suspend fun runMultiAccountPollCycle(accounts: List<GlucoseAccount>) {
        val enabledAccounts = accounts
            .filter { it.enabled }
            .sortedWith(GlucoseAccount.Comparator)

        val results = try {
            glucoseRepository.refreshAllEnabledAccounts()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Log.w(TAG, "Unexpected error during multi-account glucose refresh (${e.javaClass.simpleName})")
            emptyMap()
        }

        for ((accountId, refreshResult) in results) {
            when (refreshResult) {
                is GlucoseRefreshResult.NewData -> {
                    Log.d(
                        TAG,
                        "Account=$accountId poll succeeded with ${refreshResult.newReadingCount} new reading(s) " +
                            "(source=${refreshResult.source})",
                    )
                }

                is GlucoseRefreshResult.NoNewData -> {
                    Log.d(
                        TAG,
                        "Account=$accountId poll succeeded with no new readings (source=${refreshResult.source})",
                    )
                }

                is GlucoseRefreshResult.RequestFailed -> {
                    // Never log raw exception stack traces or credentials.
                    Log.w(
                        TAG,
                        "Account=$accountId poll failed (reason=${refreshResult.reason}): ${refreshResult.message}",
                    )
                }
            }
        }

        try {
            val sounds = followerPreferencesDataStore.alarmSounds.first()
            val pollStates = glucoseRepository.accountPollStates.value
            val inputs = enabledAccounts.map { account ->
                val reading = glucoseRepository.observeLatestForSubject(account.subjectId).first()
                val pollState = pollStates[account.id]
                AccountEvaluationInput(
                    account = account,
                    reading = reading,
                    lastSuccessfulPollMillis = pollState?.lastSuccessfulPollMillis,
                    pollResult = results[account.id] ?: pollState?.lastRefreshResult,
                )
            }

            val persistedSnoozes = readPersistedSnoozesIfNeeded()
            evaluationMutex.withLock {
                isMultiAccountMode = true
                latestMultiAccountInputs = inputs
                latestAlarmSounds = sounds
                val primaryInput = selectPrimaryInput(inputs)
                latestReading = primaryInput?.reading
                latestSubject = primaryInput?.account?.toGlucoseSubject() ?: GlucoseSubject.self()
                hydrateMultiAccountSnoozesLocked(
                    accounts = inputs.map { it.account },
                    persistedSnoozes = persistedSnoozes,
                )
                glucoseNotificationChannels.ensureAlarmChannels(sounds)
                evaluateMultiAccountAndActLocked(
                    inputs = inputs,
                    sounds = sounds,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Log.w(TAG, "Failed to evaluate multi-account glucose state after poll (${e.javaClass.simpleName})")
        }
    }

    private suspend fun runLegacySingleAccountPollCycle() {
        val refreshResult = try {
            glucoseRepository.refresh()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Log.w(TAG, "Unexpected error during glucose refresh (${e.javaClass.simpleName})")
            GlucoseRefreshResult.RequestFailed(
                reason = GlucoseRefreshFailureReason.UNKNOWN,
                message = "Unexpected error during glucose refresh",
            )
        }

        when (refreshResult) {
            is GlucoseRefreshResult.NewData -> {
                Log.d(
                    TAG,
                    "Glucose poll succeeded with ${refreshResult.newReadingCount} new reading(s) (source=${refreshResult.source})",
                )
            }

            is GlucoseRefreshResult.NoNewData -> {
                Log.d(TAG, "Glucose poll succeeded with no new readings (source=${refreshResult.source})")
            }

            is GlucoseRefreshResult.RequestFailed -> {
                // Never log raw exception stack traces that could expose URL query params or tokens.
                Log.w(
                    TAG,
                    "Glucose poll request failed (reason=${refreshResult.reason}): ${refreshResult.message}",
                )
            }
        }

        try {
            val persistedSnoozes = readPersistedSnoozesIfNeeded()
            evaluationMutex.withLock {
                // Re-read the latest persisted rule/reading so NO_DATA timeouts and snooze expiries
                // fire promptly even if refresh() produced no new reading or failed.
                val rule = followerPreferencesDataStore.alarmRule.first()
                val reading = glucoseRepository.observeLatest().first()
                val sounds = followerPreferencesDataStore.alarmSounds.first()
                val subject = glucoseRepository.observeActiveSubject().first()
                isMultiAccountMode = false
                latestReading = reading
                latestSubject = subject
                latestAlarmSounds = sounds
                hydrateLegacySnoozeLocked(subject.id, persistedSnoozes)
                glucoseNotificationChannels.ensureAlarmChannels(sounds)
                evaluateAndActLocked(
                    reading = reading,
                    rule = rule,
                    sounds = sounds,
                    subject = subject,
                    pollResult = refreshResult,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Log.w(TAG, "Failed to evaluate glucose state after poll (${e.javaClass.simpleName})")
        }
    }

    private fun handleSnooze(
        accountIdExtra: String?,
        reasonExtra: String?,
        snoozeOverrideMinutes: Int,
        isTestAlarm: Boolean,
        notificationIdExtra: Int = -1,
    ) {
        serviceScope.launch {
            val snoozeMinutes = if (snoozeOverrideMinutes > 0) {
                snoozeOverrideMinutes
            } else {
                followerPreferencesDataStore.snoozeMinutes.first()
            }

            val parsedReason = reasonExtra?.let { raw ->
                runCatching { AlarmReason.valueOf(raw) }.getOrNull()
            }

            val isFollowerActive = observeJob?.isActive == true ||
                followerPreferencesDataStore.glucoseFollowerEnabled.first()

            val targetAccount = accountIdExtra?.trim()?.takeIf { it.isNotBlank() }?.let { acctId ->
                runCatching { glucoseAccountRepository.getAccount(acctId) }.getOrNull()
            }

            var snoozeToPersist: Pair<String, AlarmState.Snoozed>? = null
            evaluationMutex.withLock {
                if (isTestAlarm) {
                    val cancelId = if (notificationIdExtra > 0 && notificationIdExtra != STATUS_NOTIFICATION_ID) {
                        notificationIdExtra
                    } else {
                        TEST_ALARM_NOTIFICATION_ID
                    }
                    notificationManager.cancel(cancelId)
                } else if (isMultiAccountMode || targetAccount != null) {
                    val now = System.currentTimeMillis()
                    if (isMultiAccountMode && latestMultiAccountInputs.isNotEmpty()) {
                        val plan = multiAccountCoordinator.snooze(
                            accountId = accountIdExtra,
                            reasonOverride = parsedReason,
                            snoozeMinutes = snoozeMinutes,
                            now = now,
                            isTestAlarm = false,
                            inputs = latestMultiAccountInputs,
                        )
                        plan.cancelledNotificationIds.forEach { id ->
                            notificationManager.cancel(id)
                        }
                        plan.alarmActions.forEach { item ->
                            if (item.action is AlarmNotificationAction.Cancel) {
                                notificationManager.cancel(item.notificationId)
                            }
                            val snoozedState =
                                multiAccountCoordinator.alarmStateFor(item.accountId) as? AlarmState.Snoozed
                            val subjectId = latestMultiAccountInputs
                                .firstOrNull { it.account.id == item.accountId }
                                ?.account
                                ?.subjectId
                                ?: targetAccount?.takeIf { it.id == item.accountId }?.subjectId
                            if (snoozedState != null && subjectId != null) {
                                snoozeToPersist = subjectId to snoozedState
                                persistedSnoozeSubjectIds.add(subjectId)
                            }
                        }
                        if (notificationIdExtra > 0 && notificationIdExtra != STATUS_NOTIFICATION_ID) {
                            notificationManager.cancel(notificationIdExtra)
                        }
                        if (isFollowerActive) {
                            lastStatusNotificationSpec = plan.statusUpdate
                            postNotificationSafely(
                                id = plan.statusUpdate.notificationId,
                                notification = buildStatusNotification(plan.statusUpdate),
                            )
                        }
                    } else if (targetAccount != null) {
                        // Service restarted right before user tapped Snooze on an account notification:
                        // cancel the exact notification ID and persist snooze strictly for that subject.
                        val cancelId = if (notificationIdExtra > 0 && notificationIdExtra != STATUS_NOTIFICATION_ID) {
                            notificationIdExtra
                        } else if (targetAccount.isSelf) {
                            ALARM_NOTIFICATION_ID
                        } else {
                            multiAccountCoordinator.notificationIdFor(targetAccount.id) ?: ALARM_NOTIFICATION_ID
                        }
                        notificationManager.cancel(cancelId)

                        if (parsedReason != null) {
                            val clampedMinutes = snoozeMinutes.coerceAtLeast(1)
                            val snoozedState = AlarmState.Snoozed(
                                until = now + clampedMinutes * 60_000L,
                                previousReason = parsedReason,
                            )
                            multiAccountCoordinator.restoreSnoozedStates(
                                accounts = listOf(targetAccount),
                                snoozedBySubjectId = mapOf(targetAccount.subjectId to snoozedState),
                                now = now,
                            )
                            snoozeToPersist = targetAccount.subjectId to snoozedState
                            persistedSnoozeSubjectIds.add(targetAccount.subjectId)
                        }
                    }
                } else {
                    val plan = coordinator.snooze(
                        reasonOverride = parsedReason,
                        snoozeMinutes = snoozeMinutes,
                        now = System.currentTimeMillis(),
                        isTestAlarm = false,
                        reading = latestReading,
                        lastSuccessfulPollMillis = currentLastSuccessfulPollMillis(),
                        subjectLabel = notificationSubjectLabel(latestSubject),
                    )
                    (coordinator.currentState as? AlarmState.Snoozed)?.let { snoozedState ->
                        snoozeToPersist = latestSubject.id to snoozedState
                        persistedSnoozeSubjectIds.add(latestSubject.id)
                    }

                    // Always cancel ONLY the alarm notification; never cancel STATUS_NOTIFICATION_ID here.
                    val cancelId = if (notificationIdExtra > 0 && notificationIdExtra != STATUS_NOTIFICATION_ID) {
                        notificationIdExtra
                    } else {
                        ALARM_NOTIFICATION_ID
                    }
                    notificationManager.cancel(cancelId)

                    if (isFollowerActive) {
                        lastStatusNotificationSpec = plan.statusUpdate
                        postNotificationSafely(
                            id = plan.statusUpdate.notificationId,
                            notification = buildStatusNotification(plan.statusUpdate),
                        )
                    }
                }
            }
            snoozeToPersist?.let { (subjectId, snoozedState) ->
                followerPreferencesDataStore.recordSnooze(subjectId, snoozedState)
            }

            if (!isFollowerActive) {
                stopTransientForegroundService()
            }
        }
    }

    private fun handleTestAlarm(reason: AlarmReason) {
        serviceScope.launch {
            val sounds = followerPreferencesDataStore.alarmSounds.first()
            val subject = glucoseRepository.observeActiveSubject().first()
            latestAlarmSounds = sounds
            latestSubject = subject
            glucoseNotificationChannels.ensureAlarmChannels(sounds)

            val urgentChannelId = GlucoseNotificationChannels.channelIdForUrgentLow(sounds.urgentLowSoundUri)
            val standardChannelId = GlucoseNotificationChannels.channelIdForStandardAlarm(sounds.standardAlarmSoundUri)
            val targetChannelId = if (reason == AlarmReason.URGENT_LOW) urgentChannelId else standardChannelId
            if (!glucoseNotificationChannels.isAlarmChannelImportanceSufficient(targetChannelId)) {
                Log.w(
                    TAG,
                    "Triggering test alarm, but '$targetChannelId' importance is below IMPORTANCE_HIGH",
                )
            }

            val isFollowerActive = observeJob?.isActive == true ||
                followerPreferencesDataStore.glucoseFollowerEnabled.first()

            evaluationMutex.withLock {
                val testSpec = coordinator.createTestAlarmSpec(
                    reason = reason,
                    urgentLowChannelId = urgentChannelId,
                    standardAlarmChannelId = standardChannelId,
                    subjectLabel = notificationSubjectLabel(subject),
                )
                postNotificationSafely(
                    id = testSpec.notificationId,
                    notification = buildAlarmNotification(testSpec),
                )
            }

            // If background following isn't enabled, remove the temporary foreground service
            // while leaving ALARM_NOTIFICATION_ID visible so the user can inspect and dismiss it.
            if (!isFollowerActive) {
                stopTransientForegroundService()
            }
        }
    }

    private fun handleStop() {
        observeJob?.cancel()
        pollJob?.cancel()
        exactAlarmScheduler.stop()
        multiAccountCoordinator.allTrackedNotificationIds().forEach { id ->
            notificationManager.cancel(id)
        }
        notificationManager.cancel(ALARM_NOTIFICATION_ID)
        notificationManager.cancel(TEST_ALARM_NOTIFICATION_ID)
        multiAccountCoordinator.reset()
        lastStatusNotificationSpec = null
        snoozesRestoredFromStore = false

        serviceScope.launch {
            try {
                followerPreferencesDataStore.setGlucoseFollowerEnabled(false)
            } catch (e: Throwable) {
                Log.w(TAG, "Failed to persist glucose_follower_enabled=false on stop", e)
            } finally {
                stopTransientForegroundService()
            }
        }
    }

    private suspend fun stopTransientForegroundService() {
        withContext(Dispatchers.Main) {
            ServiceCompat.stopForeground(
                this@FollowerService,
                ServiceCompat.STOP_FOREGROUND_REMOVE,
            )
            stopSelf()
        }
    }

    private fun evaluateAndActLocked(
        reading: GlucoseReading?,
        rule: AlarmRule,
        sounds: GlucoseAlarmSounds = latestAlarmSounds,
        subject: GlucoseSubject = latestSubject,
        pollResult: GlucoseRefreshResult? = coordinator.lastPollResult,
    ) {
        val urgentChannelId = GlucoseNotificationChannels.channelIdForUrgentLow(sounds.urgentLowSoundUri)
        val standardChannelId = GlucoseNotificationChannels.channelIdForStandardAlarm(sounds.standardAlarmSoundUri)
        val plan = coordinator.evaluate(
            reading = reading,
            rule = rule,
            now = System.currentTimeMillis(),
            lastSuccessfulPollMillis = currentLastSuccessfulPollMillis(),
            pollResult = pollResult,
            urgentLowChannelId = urgentChannelId,
            standardAlarmChannelId = standardChannelId,
            subjectLabel = notificationSubjectLabel(subject),
        )
        applyNotificationPlan(plan)
        if (coordinator.currentState !is AlarmState.Snoozed &&
            persistedSnoozeSubjectIds.remove(subject.id)
        ) {
            serviceScope.launch {
                followerPreferencesDataStore.clearSnooze(subject.id)
            }
        }
    }

    private fun evaluateMultiAccountAndActLocked(
        inputs: List<AccountEvaluationInput>,
        sounds: GlucoseAlarmSounds = latestAlarmSounds,
    ) {
        val urgentChannelId = GlucoseNotificationChannels.channelIdForUrgentLow(sounds.urgentLowSoundUri)
        val standardChannelId = GlucoseNotificationChannels.channelIdForStandardAlarm(sounds.standardAlarmSoundUri)
        val plan = multiAccountCoordinator.evaluateAll(
            inputs = inputs,
            now = System.currentTimeMillis(),
            urgentLowChannelId = urgentChannelId,
            standardAlarmChannelId = standardChannelId,
        )
        applyMultiAccountNotificationPlan(plan)

        val clearedSubjectIds = buildList {
            val activeSubjectIds = inputs.map { it.account.subjectId }.toSet()
            val iter = persistedSnoozeSubjectIds.iterator()
            while (iter.hasNext()) {
                val trackedSubjectId = iter.next()
                val matchingAccount = inputs.firstOrNull { it.account.subjectId == trackedSubjectId }?.account
                val stillSnoozed = matchingAccount != null &&
                    trackedSubjectId in activeSubjectIds &&
                    multiAccountCoordinator.alarmStateFor(matchingAccount.id) is AlarmState.Snoozed
                if (!stillSnoozed) {
                    iter.remove()
                    add(trackedSubjectId)
                }
            }
        }
        if (clearedSubjectIds.isNotEmpty()) {
            serviceScope.launch {
                clearedSubjectIds.forEach { subjectId ->
                    followerPreferencesDataStore.clearSnooze(subjectId)
                }
            }
        }
    }

    private fun selectPrimaryInput(
        inputs: List<AccountEvaluationInput>,
    ): AccountEvaluationInput? {
        val primaryAccount = GlucoseAccount.selectPrimary(inputs.map { it.account }) ?: return null
        return inputs.firstOrNull { it.account.id == primaryAccount.id }
    }

    private fun notificationSubjectLabel(subject: GlucoseSubject): String? =
        if (subject.type == GlucoseSubjectType.OTHER) subject.resolvedDisplayName else null

    private suspend fun readPersistedSnoozesIfNeeded(): Map<String, AlarmState.Snoozed> {
        if (snoozesRestoredFromStore) return emptyMap()
        return try {
            followerPreferencesDataStore.observeSnoozedAlarms().first()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Log.w(TAG, "Unable to read persisted snoozes (${e.javaClass.simpleName})")
            emptyMap()
        }
    }

    private fun hydrateLegacySnoozeLocked(
        subjectId: String,
        persistedSnoozes: Map<String, AlarmState.Snoozed>,
    ) {
        if (snoozesRestoredFromStore) return
        snoozesRestoredFromStore = true
        val now = System.currentTimeMillis()
        persistedSnoozes[subjectId]?.takeIf { it.until > now }?.let { snoozed ->
            coordinator.restoreSnoozedState(snoozed = snoozed, now = now)
            persistedSnoozeSubjectIds.add(subjectId)
        }
    }

    private fun hydrateMultiAccountSnoozesLocked(
        accounts: List<GlucoseAccount>,
        persistedSnoozes: Map<String, AlarmState.Snoozed>,
    ) {
        if (snoozesRestoredFromStore) return
        snoozesRestoredFromStore = true
        val now = System.currentTimeMillis()
        multiAccountCoordinator.restoreSnoozedStates(
            accounts = accounts,
            snoozedBySubjectId = persistedSnoozes,
            now = now,
        )
        accounts.forEach { account ->
            if (persistedSnoozes[account.subjectId]?.until?.let { it > now } == true) {
                persistedSnoozeSubjectIds.add(account.subjectId)
            }
        }
    }

    private fun applyNotificationPlan(plan: FollowerNotificationPlan) {
        // Always update the ongoing status notification in place using STATUS_NOTIFICATION_ID.
        lastStatusNotificationSpec = plan.statusUpdate
        postNotificationSafely(
            id = plan.statusUpdate.notificationId,
            notification = buildStatusNotification(plan.statusUpdate),
        )

        applyAlarmAction(
            notificationId = ALARM_NOTIFICATION_ID,
            alarmAction = plan.alarmAction,
        )
    }

    private fun applyMultiAccountNotificationPlan(plan: MultiAccountNotificationPlan) {
        lastStatusNotificationSpec = plan.statusUpdate
        postNotificationSafely(
            id = plan.statusUpdate.notificationId,
            notification = buildStatusNotification(plan.statusUpdate),
        )

        plan.cancelledNotificationIds.forEach { staleId ->
            notificationManager.cancel(staleId)
        }

        plan.alarmActions.forEach { accountAction ->
            applyAlarmAction(
                notificationId = accountAction.notificationId,
                alarmAction = accountAction.action,
            )
        }
    }

    private fun applyAlarmAction(
        notificationId: Int,
        alarmAction: AlarmNotificationAction,
    ) {
        when (alarmAction) {
            is AlarmNotificationAction.Post -> {
                if (!glucoseNotificationChannels.isAlarmChannelImportanceSufficient(alarmAction.spec.channelId)) {
                    Log.w(
                        TAG,
                        "Posting alarm on '${alarmAction.spec.channelId}', " +
                            "but channel importance is below IMPORTANCE_HIGH",
                    )
                }
                postNotificationSafely(
                    id = alarmAction.spec.notificationId,
                    notification = buildAlarmNotification(alarmAction.spec),
                )
            }

            AlarmNotificationAction.Cancel -> {
                // Condition cleared or snoozed: cancel ONLY this account's alarm notification,
                // leaving the ongoing status notification and other accounts' alarms active.
                notificationManager.cancel(notificationId)
            }

            AlarmNotificationAction.NoChange -> {
                // Same Active reason (debounced): do not re-post the alarm notification;
                // the ongoing status notification above has already been updated in place.
            }
        }
    }

    private fun promoteToForeground(notification: Notification) {
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(
            this,
            STATUS_NOTIFICATION_ID,
            notification,
            fgsType,
        )
    }

    private fun buildStatusNotification(spec: StatusNotificationSpec): Notification {
        val builder = NotificationCompat.Builder(this, spec.channelId)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle(spec.title)
            .setContentText(spec.contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(buildOpenAppPendingIntent())

        spec.readingTimestampMillis?.let { ts ->
            builder.setWhen(ts).setShowWhen(true)
        }

        return builder.build()
    }

    private fun buildAlarmNotification(spec: AlarmNotificationSpec): Notification {
        val priority = when (spec.priority) {
            NotificationPriority.MAX -> NotificationCompat.PRIORITY_MAX
            NotificationPriority.HIGH -> NotificationCompat.PRIORITY_HIGH
            NotificationPriority.NORMAL -> NotificationCompat.PRIORITY_HIGH
        }

        val openAppIntent = buildOpenAppPendingIntent()
        val builder = NotificationCompat.Builder(this, spec.channelId)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle(spec.title)
            .setContentText(spec.body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(spec.body))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(priority)
            .setOnlyAlertOnce(false)
            .setAutoCancel(spec.isTestAlarm)
            .setContentIntent(openAppIntent)

        spec.snoozeReason?.let { reason ->
            val actionLabel = if (spec.isTestAlarm) "Dismiss" else "Snooze"
            builder.addAction(
                android.R.drawable.ic_lock_idle_alarm,
                actionLabel,
                buildSnoozePendingIntent(
                    reason = reason,
                    isTestAlarm = spec.isTestAlarm,
                    accountId = spec.accountId,
                    notificationId = spec.notificationId,
                ),
            )
        }

        if (spec.useFullScreenIntent) {
            val canUseFullScreen = Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE ||
                notificationManager.canUseFullScreenIntent()
            if (canUseFullScreen) {
                builder.setFullScreenIntent(
                    buildFullScreenAlarmPendingIntent(spec),
                    true,
                )
            } else {
                Log.w(
                    TAG,
                    "Full-screen intent permission not granted on API ${Build.VERSION.SDK_INT}; " +
                        "posting high-priority URGENT_LOW notification without full-screen launch",
                )
            }
        }

        return builder.build()
    }

    private fun buildOpenAppPendingIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            this,
            REQUEST_CODE_OPEN_APP,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun buildFullScreenAlarmPendingIntent(spec: AlarmNotificationSpec): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_FROM_URGENT_ALARM, true)
            putExtra(EXTRA_IS_TEST_ALARM, spec.isTestAlarm)
            spec.snoozeReason?.let { putExtra(EXTRA_ALARM_REASON, it.name) }
            spec.accountId?.let { putExtra(EXTRA_ACCOUNT_ID, it) }
        }
        val offset = (spec.notificationId - ALARM_NOTIFICATION_ID).coerceAtLeast(0)
        return PendingIntent.getActivity(
            this,
            REQUEST_CODE_FULL_SCREEN_ALARM_BASE + offset,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun buildSnoozePendingIntent(
        reason: AlarmReason,
        isTestAlarm: Boolean,
        accountId: String? = null,
        notificationId: Int = ALARM_NOTIFICATION_ID,
    ): PendingIntent {
        val intent = Intent(this, FollowerService::class.java).apply {
            action = ACTION_SNOOZE
            putExtra(EXTRA_ALARM_REASON, reason.name)
            putExtra(EXTRA_IS_TEST_ALARM, isTestAlarm)
            putExtra(EXTRA_NOTIFICATION_ID, notificationId)
            if (!accountId.isNullOrBlank()) {
                putExtra(EXTRA_ACCOUNT_ID, accountId)
            }
        }
        val requestCode = if (isTestAlarm) {
            REQUEST_CODE_SNOOZE_TEST
        } else {
            val offset = (notificationId - ALARM_NOTIFICATION_ID).coerceAtLeast(0)
            REQUEST_CODE_SNOOZE_BASE + offset
        }
        return PendingIntent.getForegroundService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun postNotificationSafely(id: Int, notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            Log.w(TAG, "POST_NOTIFICATIONS not granted; skipping notification $id")
            return
        }
        try {
            notificationManager.notify(id, notification)
        } catch (e: SecurityException) {
            Log.w(TAG, "SecurityException posting notification $id", e)
        }
    }

    private fun currentLastSuccessfulPollMillis(): Long? =
        if (::glucoseRepository.isInitialized) {
            glucoseRepository.lastSuccessfulPoll.value
        } else {
            null
        }

    companion object {
        private const val TAG = "FollowerService"

        const val STATUS_NOTIFICATION_ID = 42_001
        const val ALARM_NOTIFICATION_ID = 42_002
        const val TEST_ALARM_NOTIFICATION_ID = 42_003
        const val OTHER_ALARM_NOTIFICATION_ID_BASE = 42_010

        private const val REQUEST_CODE_OPEN_APP = 42_100
        private const val REQUEST_CODE_SNOOZE_TEST = 42_103
        private const val REQUEST_CODE_SNOOZE_BASE = 42_200
        private const val REQUEST_CODE_FULL_SCREEN_ALARM_BASE = 42_300

        const val ACTION_START = "com.neon.ascent.follower.ACTION_START"
        const val ACTION_STOP = "com.neon.ascent.follower.ACTION_STOP"
        const val ACTION_SNOOZE = "com.neon.ascent.follower.ACTION_SNOOZE"
        const val ACTION_TEST_ALARM = "com.neon.ascent.follower.ACTION_TEST_ALARM"

        const val EXTRA_ALARM_REASON = "extra_alarm_reason"
        const val EXTRA_SNOOZE_MINUTES = "extra_snooze_minutes"
        const val EXTRA_IS_TEST_ALARM = "extra_is_test_alarm"
        const val EXTRA_FROM_URGENT_ALARM = "extra_from_urgent_alarm"
        const val EXTRA_ACCOUNT_ID = "extra_account_id"
        const val EXTRA_NOTIFICATION_ID = "extra_notification_id"

        /** Starts [FollowerService] as a foreground service. */
        fun start(context: Context) {
            val intent = Intent(context, FollowerService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }

        /** Requests a clean stop of [FollowerService], cancelling alarms and removing foreground state. */
        fun stop(context: Context) {
            val intent = Intent(context, FollowerService::class.java).apply {
                action = ACTION_STOP
            }
            try {
                context.startService(intent)
            } catch (e: IllegalStateException) {
                Log.w(TAG, "Service not running or cannot start to stop; stopping directly", e)
                context.stopService(Intent(context, FollowerService::class.java))
            }
        }

        /** Requests snoozing the active alarm on a running [FollowerService]. */
        fun snooze(
            context: Context,
            minutes: Int,
            reason: AlarmReason? = null,
            accountId: String? = null,
        ) {
            val intent = Intent(context, FollowerService::class.java).apply {
                action = ACTION_SNOOZE
                putExtra(EXTRA_SNOOZE_MINUTES, minutes.coerceAtLeast(1))
                if (reason != null) {
                    putExtra(EXTRA_ALARM_REASON, reason.name)
                }
                if (!accountId.isNullOrBlank()) {
                    putExtra(EXTRA_ACCOUNT_ID, accountId)
                }
            }
            try {
                context.startService(intent)
            } catch (e: IllegalStateException) {
                Log.w(TAG, "Unable to dispatch snooze intent to FollowerService", e)
            }
        }

        /**
         * Forces a high-priority test alarm notification through [FollowerService] on the
         * `glucose_alarm` channel, even without live glucose data or active polling.
         */
        fun triggerTestAlarm(
            context: Context,
            reason: AlarmReason = AlarmReason.URGENT_LOW,
        ) {
            val intent = Intent(context, FollowerService::class.java).apply {
                action = ACTION_TEST_ALARM
                putExtra(EXTRA_ALARM_REASON, reason.name)
            }
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (e: IllegalStateException) {
                Log.w(TAG, "Unable to dispatch test alarm intent to FollowerService", e)
            } catch (e: SecurityException) {
                Log.w(TAG, "Missing permission to dispatch test alarm intent to FollowerService", e)
            }
        }
    }
}
