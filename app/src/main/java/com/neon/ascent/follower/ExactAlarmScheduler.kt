package com.neon.ascent.follower

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Schedules and cancels Doze-resilient polling alarms for the Dexcom follower service
 * using [AlarmManager.setExactAndAllowWhileIdle].
 */
@Singleton
class ExactAlarmScheduler @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {

    private val alarmManager: AlarmManager?
        get() = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager

    private val prefs by lazy {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    /**
     * Returns `true` when the app holds permission to schedule exact alarms (API 31+).
     */
    fun canScheduleExactAlarms(): Boolean = alarmManager?.canScheduleExactAlarms() == true

    /**
     * Builds the system settings intent allowing the user to grant `SCHEDULE_EXACT_ALARM`.
     */
    fun createExactAlarmSettingsIntent(): Intent = Intent(
        Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
        Uri.fromParts("package", context.packageName, null),
    )

    /**
     * Returns `true` if periodic follower polling is currently enabled.
     */
    fun isScheduled(): Boolean = prefs.getBoolean(KEY_ACTIVE, false)

    /**
     * Returns the persisted polling interval in milliseconds (defaults to [DEFAULT_INTERVAL_MILLIS]).
     */
    fun getIntervalMillis(): Long =
        prefs.getLong(KEY_INTERVAL_MS, DEFAULT_INTERVAL_MILLIS).coerceAtLeast(MIN_INTERVAL_MILLIS)

    /**
     * Enables periodic polling at [intervalMillis] and schedules the next alarm trigger.
     *
     * @param intervalMillis Desired cadence in milliseconds (default 90 seconds; clamped to at least 60 seconds).
     * @return `true` if scheduled with [AlarmManager.setExactAndAllowWhileIdle], `false` if exact alarm
     *   permission is missing and scheduling fell back to an inexact idle-allowed alarm (or failed).
     */
    fun start(intervalMillis: Long = DEFAULT_INTERVAL_MILLIS): Boolean {
        val safeInterval = intervalMillis.coerceAtLeast(MIN_INTERVAL_MILLIS)
        prefs.edit {
            putBoolean(KEY_ACTIVE, true)
            putLong(KEY_INTERVAL_MS, safeInterval)
        }
        return scheduleNext(safeInterval)
    }

    /**
     * Schedules the next single wake-up trigger if polling is currently active.
     *
     * Intended to be called both on initial [start] and from [FollowerPollReceiver] after each trigger
     * to maintain a Doze-surviving cadence.
     *
     * @return `true` if scheduled via [AlarmManager.setExactAndAllowWhileIdle], `false` otherwise.
     */
    fun scheduleNext(intervalMillis: Long = getIntervalMillis()): Boolean {
        if (!isScheduled()) return false

        val manager = alarmManager ?: run {
            Log.e(TAG, "AlarmManager unavailable; cannot schedule follower poll")
            return false
        }

        val safeInterval = intervalMillis.coerceAtLeast(MIN_INTERVAL_MILLIS)
        val triggerAtElapsed = SystemClock.elapsedRealtime() + safeInterval
        val pendingIntent = buildPendingIntent()

        return if (manager.canScheduleExactAlarms()) {
            try {
                manager.setExactAndAllowWhileIdle(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    triggerAtElapsed,
                    pendingIntent,
                )
                true
            } catch (e: SecurityException) {
                Log.w(TAG, "Exact alarm permission denied; falling back to inexact idle alarm", e)
                manager.setAndAllowWhileIdle(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    triggerAtElapsed,
                    pendingIntent,
                )
                false
            }
        } else {
            Log.w(TAG, "SCHEDULE_EXACT_ALARM not granted; falling back to setAndAllowWhileIdle")
            manager.setAndAllowWhileIdle(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                triggerAtElapsed,
                pendingIntent,
            )
            false
        }
    }

    /**
     * Stops periodic polling and cancels any pending alarm trigger.
     */
    fun stop() {
        prefs.edit {
            putBoolean(KEY_ACTIVE, false)
        }

        val existing = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_POLL,
            buildBroadcastIntent(),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        )
        if (existing != null) {
            alarmManager?.cancel(existing)
            existing.cancel()
        }
    }

    private fun buildBroadcastIntent(): Intent =
        Intent(context, FollowerPollReceiver::class.java).setAction(ACTION_POLL_TICK)

    private fun buildPendingIntent(): PendingIntent = PendingIntent.getBroadcast(
        context,
        REQUEST_CODE_POLL,
        buildBroadcastIntent(),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    companion object {
        private const val TAG = "ExactAlarmScheduler"
        private const val PREFS_NAME = "follower_exact_alarm_prefs"
        private const val KEY_ACTIVE = "active"
        private const val KEY_INTERVAL_MS = "interval_ms"
        private const val REQUEST_CODE_POLL = 41_001

        /** Default 90-second polling cadence (within the 90–120s reliability target). */
        const val DEFAULT_INTERVAL_MILLIS = 90_000L

        /** Minimum permitted interval to prevent runaway wake-up loops. */
        const val MIN_INTERVAL_MILLIS = 60_000L

        /** Broadcast action sent by [AlarmManager] to [FollowerPollReceiver]. */
        const val ACTION_POLL_TICK = "com.neon.ascent.follower.ACTION_POLL_TICK"

        /** Service action sent by [FollowerPollReceiver] to trigger an immediate poll cycle. */
        const val ACTION_FOLLOWER_POLL = "com.neon.ascent.follower.ACTION_POLL"

        /** Fully qualified class name of the follower foreground service. */
        const val FOLLOWER_SERVICE_CLASS_NAME = "com.neon.ascent.follower.FollowerService"
    }
}
