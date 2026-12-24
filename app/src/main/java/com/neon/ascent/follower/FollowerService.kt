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
import com.neon.ascent.core.domain.alarm.NotificationPriority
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Foreground service that keeps Dexcom Share polling alive, observes [GlucoseRepository],
 * evaluates readings via [FollowerNotificationCoordinator], and manages the in-place ongoing
 * status notification ([STATUS_NOTIFICATION_ID]) and critical alarm notifications
 * ([ALARM_NOTIFICATION_ID]).
 */
@AndroidEntryPoint
class FollowerService : Service() {

    @Inject
    lateinit var glucoseRepository: GlucoseRepository

    @Inject
    lateinit var exactAlarmScheduler: ExactAlarmScheduler

    @Inject
    lateinit var glucoseNotificationChannels: GlucoseNotificationChannels

    @Inject
    lateinit var followerPreferencesDataStore: FollowerPreferencesDataStore

    @Inject
    lateinit var batteryOptimizationHelper: BatteryOptimizationHelper

    private val coordinator = FollowerNotificationCoordinator()
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val evaluationMutex = Mutex()

    private var observeJob: Job? = null
    private var pollJob: Job? = null
    private var latestReading: GlucoseReading? = null
    private var latestSubject: GlucoseSubject = GlucoseSubject.self()
    private var latestAlarmSounds: GlucoseAlarmSounds = GlucoseAlarmSounds()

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
        // wakes are always satisfied within the platform window without creating duplicate notifications.
        promoteToForeground(
            buildStatusNotification(
                coordinator.buildStatusSpec(
                    reading = latestReading,
                    lastSuccessfulPollMillis = currentLastSuccessfulPollMillis(),
                ),
            ),
        )

        when (intent?.action) {
            ACTION_STOP -> {
                handleStop()
                return START_NOT_STICKY
            }

            ACTION_SNOOZE -> {
                val reasonExtra = intent.getStringExtra(EXTRA_ALARM_REASON)
                val snoozeOverrideMinutes = intent.getIntExtra(EXTRA_SNOOZE_MINUTES, -1)
                val isTestAlarm = intent.getBooleanExtra(EXTRA_IS_TEST_ALARM, false)
                handleSnooze(
                    reasonExtra = reasonExtra,
                    snoozeOverrideMinutes = snoozeOverrideMinutes,
                    isTestAlarm = isTestAlarm,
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

    private data class ObservedFollowerState(
        val reading: GlucoseReading?,
        val rule: AlarmRule,
        val sounds: GlucoseAlarmSounds,
        val subject: GlucoseSubject,
    )

    private fun ensureObserving() {
        if (observeJob?.isActive == true) return

        observeJob = serviceScope.launch {
            combine(
                glucoseRepository.observeLatest(),
                followerPreferencesDataStore.alarmRule,
                followerPreferencesDataStore.alarmSounds,
                glucoseRepository.observeActiveSubject(),
            ) { reading, rule, sounds, subject ->
                ObservedFollowerState(
                    reading = reading,
                    rule = rule,
                    sounds = sounds,
                    subject = subject,
                )
            }.collect { observed ->
                evaluationMutex.withLock {
                    latestReading = observed.reading
                    latestSubject = observed.subject
                    latestAlarmSounds = observed.sounds
                    glucoseNotificationChannels.ensureAlarmChannels(observed.sounds)
                    evaluateAndActLocked(
                        reading = observed.reading,
                        rule = observed.rule,
                        sounds = observed.sounds,
                        subject = observed.subject,
                    )
                }
            }
        }
    }

    private fun triggerPollCycle() {
        if (pollJob?.isActive == true) return

        pollJob = serviceScope.launch {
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
                evaluationMutex.withLock {
                    // Re-read the latest persisted rule/reading so NO_DATA timeouts and snooze expiries
                    // fire promptly even if refresh() produced no new reading or failed.
                    val rule = followerPreferencesDataStore.alarmRule.first()
                    val reading = glucoseRepository.observeLatest().first()
                    val sounds = followerPreferencesDataStore.alarmSounds.first()
                    val subject = glucoseRepository.observeActiveSubject().first()
                    latestReading = reading
                    latestSubject = subject
                    latestAlarmSounds = sounds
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
    }

    private fun handleSnooze(
        reasonExtra: String?,
        snoozeOverrideMinutes: Int,
        isTestAlarm: Boolean,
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

            evaluationMutex.withLock {
                val plan = coordinator.snooze(
                    reasonOverride = parsedReason,
                    snoozeMinutes = snoozeMinutes,
                    now = System.currentTimeMillis(),
                    isTestAlarm = isTestAlarm,
                    reading = latestReading,
                    lastSuccessfulPollMillis = currentLastSuccessfulPollMillis(),
                    subjectLabel = notificationSubjectLabel(latestSubject),
                )

                // Always cancel ONLY the alarm notification; never cancel STATUS_NOTIFICATION_ID here.
                notificationManager.cancel(ALARM_NOTIFICATION_ID)

                if (isFollowerActive) {
                    postNotificationSafely(
                        id = plan.statusUpdate.notificationId,
                        notification = buildStatusNotification(plan.statusUpdate),
                    )
                }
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
        notificationManager.cancel(ALARM_NOTIFICATION_ID)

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
    }

    private fun notificationSubjectLabel(subject: GlucoseSubject): String? =
        if (subject.type == GlucoseSubjectType.OTHER) subject.resolvedDisplayName else null

    private fun applyNotificationPlan(plan: FollowerNotificationPlan) {
        // Always update the ongoing status notification in place using STATUS_NOTIFICATION_ID.
        postNotificationSafely(
            id = plan.statusUpdate.notificationId,
            notification = buildStatusNotification(plan.statusUpdate),
        )

        when (val alarmAction = plan.alarmAction) {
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
                // Condition cleared or snoozed: cancel ONLY the alarm notification,
                // leaving the ongoing status notification active.
                notificationManager.cancel(ALARM_NOTIFICATION_ID)
            }

            AlarmNotificationAction.NoChange -> {
                // Same Active reason (debounced): do not re-post the alarm notification;
                // the ongoing status notification above has already been updated in place.
            }
        }
    }

    private fun promoteToForeground(notification: Notification) {
        ServiceCompat.startForeground(
            this,
            STATUS_NOTIFICATION_ID,
            notification,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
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
                buildSnoozePendingIntent(reason = reason, isTestAlarm = spec.isTestAlarm),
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
        }
        return PendingIntent.getActivity(
            this,
            REQUEST_CODE_FULL_SCREEN_ALARM,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun buildSnoozePendingIntent(
        reason: AlarmReason,
        isTestAlarm: Boolean,
    ): PendingIntent {
        val intent = Intent(this, FollowerService::class.java).apply {
            action = ACTION_SNOOZE
            putExtra(EXTRA_ALARM_REASON, reason.name)
            putExtra(EXTRA_IS_TEST_ALARM, isTestAlarm)
        }
        return PendingIntent.getForegroundService(
            this,
            if (isTestAlarm) REQUEST_CODE_SNOOZE_TEST else REQUEST_CODE_SNOOZE,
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

        private const val REQUEST_CODE_OPEN_APP = 42_100
        private const val REQUEST_CODE_SNOOZE = 42_101
        private const val REQUEST_CODE_FULL_SCREEN_ALARM = 42_102
        private const val REQUEST_CODE_SNOOZE_TEST = 42_103

        const val ACTION_START = "com.neon.ascent.follower.ACTION_START"
        const val ACTION_STOP = "com.neon.ascent.follower.ACTION_STOP"
        const val ACTION_SNOOZE = "com.neon.ascent.follower.ACTION_SNOOZE"
        const val ACTION_TEST_ALARM = "com.neon.ascent.follower.ACTION_TEST_ALARM"

        const val EXTRA_ALARM_REASON = "extra_alarm_reason"
        const val EXTRA_SNOOZE_MINUTES = "extra_snooze_minutes"
        const val EXTRA_IS_TEST_ALARM = "extra_is_test_alarm"
        const val EXTRA_FROM_URGENT_ALARM = "extra_from_urgent_alarm"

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
        fun snooze(context: Context, minutes: Int, reason: AlarmReason? = null) {
            val intent = Intent(context, FollowerService::class.java).apply {
                action = ACTION_SNOOZE
                putExtra(EXTRA_SNOOZE_MINUTES, minutes.coerceAtLeast(1))
                if (reason != null) {
                    putExtra(EXTRA_ALARM_REASON, reason.name)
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
