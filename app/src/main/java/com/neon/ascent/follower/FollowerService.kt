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
import com.neon.ascent.core.domain.alarm.AlarmDecision
import com.neon.ascent.core.domain.alarm.AlarmEngine
import com.neon.ascent.core.domain.alarm.AlarmReason
import com.neon.ascent.core.domain.alarm.AlarmRule
import com.neon.ascent.core.domain.alarm.AlarmState
import com.neon.ascent.core.domain.alarm.NotificationPriority
import com.neon.ascent.core.domain.glucose.GlucoseReading
import com.neon.ascent.core.domain.glucose.GlucoseRepository
import com.neon.ascent.core.domain.glucose.Trend
import dagger.hilt.android.AndroidEntryPoint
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
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject

/**
 * Foreground service that keeps Dexcom Share polling alive, observes [GlucoseRepository],
 * evaluates readings via [AlarmEngine], and manages ongoing status and critical alarm notifications.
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

    private val alarmEngine = AlarmEngine()
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val evaluationMutex = Mutex()

    private var observeJob: Job? = null
    private var pollJob: Job? = null

    private var currentState: AlarmState = AlarmState.Idle
    private var currentRule: AlarmRule = AlarmRule()
    private var latestReading: GlucoseReading? = null
    private var lastDecisionMessage: String = ""

    private val notificationManager: NotificationManager
        get() = getSystemService(NOTIFICATION_SERVICE) as NotificationManager

    override fun onCreate() {
        super.onCreate()
        glucoseNotificationChannels.createChannels()
        promoteToForeground(buildStatusNotification(reading = null, state = AlarmState.Idle, detail = ""))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Re-assert foreground state quickly in case the service was woken via startForegroundService.
        promoteToForeground(
            buildStatusNotification(
                reading = latestReading,
                state = currentState,
                detail = lastDecisionMessage,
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
                handleSnooze(reasonExtra, snoozeOverrideMinutes)
            }

            ExactAlarmScheduler.ACTION_FOLLOWER_POLL -> {
                ensureObserving()
                triggerPollCycle()
            }

            ACTION_START, null -> {
                serviceScope.launch {
                    followerPreferencesDataStore.setGlucoseFollowerEnabled(true)
                }
                if (!exactAlarmScheduler.isScheduled()) {
                    exactAlarmScheduler.start()
                }
                ensureObserving()
                triggerPollCycle()
            }
        }

        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        observeJob?.cancel()
        pollJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun ensureObserving() {
        if (observeJob?.isActive == true) return

        observeJob = serviceScope.launch {
            combine(
                glucoseRepository.observeLatest(),
                followerPreferencesDataStore.alarmRule,
            ) { reading, rule ->
                reading to rule
            }.collect { (reading, rule) ->
                evaluationMutex.withLock {
                    latestReading = reading
                    currentRule = rule
                    evaluateAndActLocked(reading = reading, rule = rule)
                }
            }
        }
    }

    private fun triggerPollCycle() {
        if (pollJob?.isActive == true) return

        pollJob = serviceScope.launch {
            val refreshResult = glucoseRepository.refresh()
            refreshResult.onFailure { error ->
                Log.w(TAG, "Glucose refresh failed; evaluating staleness/current state", error)
            }

            evaluationMutex.withLock {
                // Re-read the latest persisted rule/reading so NO_DATA timeouts and snooze expiries
                // fire promptly even if refresh() produced no new reading.
                val rule = followerPreferencesDataStore.alarmRule.first()
                val reading = glucoseRepository.observeLatest().first()
                currentRule = rule
                latestReading = reading
                evaluateAndActLocked(reading = reading, rule = rule)
            }
        }
    }

    private fun handleSnooze(reasonExtra: String?, snoozeOverrideMinutes: Int) {
        serviceScope.launch {
            val snoozeMinutes = if (snoozeOverrideMinutes > 0) {
                snoozeOverrideMinutes
            } else {
                followerPreferencesDataStore.snoozeMinutes.first()
            }

            evaluationMutex.withLock {
                val activeReason = (currentState as? AlarmState.Active)?.reason
                    ?: reasonExtra?.let { raw ->
                        runCatching { AlarmReason.valueOf(raw) }.getOrNull()
                    }
                    ?: return@withLock

                val until = System.currentTimeMillis() + snoozeMinutes * MILLIS_PER_MINUTE
                currentState = AlarmState.Snoozed(until = until, previousReason = activeReason)
                lastDecisionMessage = ""

                notificationManager.cancel(ALARM_NOTIFICATION_ID)
                postNotificationSafely(
                    id = STATUS_NOTIFICATION_ID,
                    notification = buildStatusNotification(
                        reading = latestReading,
                        state = currentState,
                        detail = "",
                    ),
                )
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
                withContext(Dispatchers.Main) {
                    ServiceCompat.stopForeground(this@FollowerService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
        }
    }

    private fun evaluateAndActLocked(reading: GlucoseReading?, rule: AlarmRule) {
        val now = System.currentTimeMillis()
        val decision = alarmEngine.evaluate(
            latest = reading,
            rule = rule,
            currentState = currentState,
            now = now,
        )
        currentState = decision.state
        lastDecisionMessage = decision.message

        // Always keep the ongoing status notification in sync with the latest reading and state.
        postNotificationSafely(
            id = STATUS_NOTIFICATION_ID,
            notification = buildStatusNotification(
                reading = reading,
                state = decision.state,
                detail = decision.message,
            ),
        )

        when {
            decision.shouldNotify -> {
                postNotificationSafely(
                    id = ALARM_NOTIFICATION_ID,
                    notification = buildAlarmNotification(decision, reading),
                )
            }

            decision.state is AlarmState.Idle || decision.state is AlarmState.Snoozed -> {
                notificationManager.cancel(ALARM_NOTIFICATION_ID)
            }

            // Same Active reason (debounced): do not re-post the alarm notification;
            // the ongoing status notification above has already been updated.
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

    private fun buildStatusNotification(
        reading: GlucoseReading?,
        state: AlarmState,
        detail: String,
    ): Notification {
        val title = if (reading != null) {
            formatReadingTitle(reading)
        } else {
            "Glucose Follower"
        }

        val contentText = when (state) {
            is AlarmState.Active -> detail.ifBlank { "Alarm active: ${state.reason.name}" }
            is AlarmState.Snoozed -> "Alarm snoozed until ${formatClockTime(state.until)}"
            is AlarmState.Idle -> if (reading != null) {
                "Updated ${formatClockTime(reading.timestamp)}"
            } else {
                "Waiting for glucose reading..."
            }
        }

        return NotificationCompat.Builder(this, GlucoseNotificationChannels.CHANNEL_GLUCOSE_STATUS)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle(title)
            .setContentText(contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(buildOpenAppPendingIntent())
            .build()
    }

    private fun buildAlarmNotification(
        decision: AlarmDecision,
        reading: GlucoseReading?,
    ): Notification {
        val activeState = decision.state as? AlarmState.Active
        val title = when (activeState?.reason) {
            AlarmReason.URGENT_LOW -> "URGENT LOW GLUCOSE"
            AlarmReason.LOW -> "Low Glucose Alarm"
            AlarmReason.HIGH -> "High Glucose Alarm"
            AlarmReason.NO_DATA -> "No Glucose Data"
            AlarmReason.RAPID_RISE -> "Rapid Glucose Rise"
            AlarmReason.RAPID_FALL -> "Rapid Glucose Fall"
            null -> "Glucose Alarm"
        }

        val body = buildString {
            append(decision.message.ifBlank { title })
            if (reading != null && reading.trend != Trend.None && activeState?.reason != AlarmReason.NO_DATA) {
                append(" ")
                append(reading.trend.arrow)
            }
        }

        val priority = when (decision.notificationPriority) {
            NotificationPriority.MAX -> NotificationCompat.PRIORITY_MAX
            NotificationPriority.HIGH -> NotificationCompat.PRIORITY_HIGH
            NotificationPriority.NORMAL -> NotificationCompat.PRIORITY_DEFAULT
        }

        val openAppIntent = buildOpenAppPendingIntent()
        val builder = NotificationCompat.Builder(this, GlucoseNotificationChannels.CHANNEL_GLUCOSE_ALARM)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle(title)
            .setContentText(body)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(priority)
            .setAutoCancel(false)
            .setContentIntent(openAppIntent)

        if (activeState != null) {
            builder.addAction(
                android.R.drawable.ic_lock_idle_alarm,
                "Snooze",
                buildSnoozePendingIntent(activeState.reason),
            )
        }

        if (decision.notificationPriority == NotificationPriority.MAX) {
            val canUseFullScreen = Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE ||
                notificationManager.canUseFullScreenIntent()
            if (canUseFullScreen) {
                builder.setFullScreenIntent(openAppIntent, true)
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

    private fun buildSnoozePendingIntent(reason: AlarmReason): PendingIntent {
        val intent = Intent(this, FollowerService::class.java).apply {
            action = ACTION_SNOOZE
            putExtra(EXTRA_ALARM_REASON, reason.name)
        }
        return PendingIntent.getService(
            this,
            REQUEST_CODE_SNOOZE,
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

    private fun formatReadingTitle(reading: GlucoseReading): String =
        if (reading.trend != Trend.None) {
            "${reading.value} mg/dL ${reading.trend.arrow}"
        } else {
            "${reading.value} mg/dL"
        }

    private fun formatClockTime(epochMillis: Long): String =
        TIME_FORMATTER.format(Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()))

    companion object {
        private const val TAG = "FollowerService"
        private const val MILLIS_PER_MINUTE = 60_000L

        const val STATUS_NOTIFICATION_ID = 42_001
        const val ALARM_NOTIFICATION_ID = 42_002

        private const val REQUEST_CODE_OPEN_APP = 42_100
        private const val REQUEST_CODE_SNOOZE = 42_101

        const val ACTION_START = "com.neon.ascent.follower.ACTION_START"
        const val ACTION_STOP = "com.neon.ascent.follower.ACTION_STOP"
        const val ACTION_SNOOZE = "com.neon.ascent.follower.ACTION_SNOOZE"

        const val EXTRA_ALARM_REASON = "extra_alarm_reason"
        const val EXTRA_SNOOZE_MINUTES = "extra_snooze_minutes"

        private val TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("h:mm a")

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
    }
}
