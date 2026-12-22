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

internal interface AlarmSchedulerBackend {
    fun isActive(): Boolean
    fun setActive(active: Boolean, intervalMillis: Long)
    fun getIntervalMillis(): Long
    fun canScheduleExactAlarms(): Boolean
    fun elapsedRealtime(): Long
    fun scheduleExactAndAllowWhileIdle(triggerAtElapsedMillis: Long)
    fun scheduleInexactAndAllowWhileIdle(triggerAtElapsedMillis: Long)
    fun cancelPendingAlarm()
    fun createExactAlarmSettingsIntent(): Intent
}

/**
 * Schedules and cancels Doze-resilient polling alarms for [FollowerService]
 * using [AlarmManager.setExactAndAllowWhileIdle].
 *
 * Each trigger fires [FollowerPollReceiver], which immediately calls [scheduleNext] to
 * self-reschedule the next [AlarmManager.ELAPSED_REALTIME_WAKEUP] wake-up before waking the service.
 */
@Singleton
class ExactAlarmScheduler internal constructor(
    private val backend: AlarmSchedulerBackend,
    private val logWarn: (String) -> Unit = { msg -> runCatching { Log.w(TAG, msg) } },
) {

    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) : this(
        backend = AndroidAlarmSchedulerBackend(context),
    )

    /**
     * Returns `true` when the app holds permission to schedule exact alarms (API 31+).
     */
    fun canScheduleExactAlarms(): Boolean = backend.canScheduleExactAlarms()

    /**
     * Builds the system settings intent allowing the user to grant `SCHEDULE_EXACT_ALARM`.
     */
    fun createExactAlarmSettingsIntent(): Intent = backend.createExactAlarmSettingsIntent()

    /**
     * Returns `true` if periodic follower polling is currently enabled.
     */
    fun isScheduled(): Boolean = backend.isActive()

    /**
     * Returns the persisted polling interval in milliseconds (defaults to [DEFAULT_INTERVAL_MILLIS]).
     */
    fun getIntervalMillis(): Long =
        backend.getIntervalMillis().coerceAtLeast(MIN_INTERVAL_MILLIS)

    /**
     * Enables periodic polling at [intervalMillis] and schedules the next alarm trigger using
     * [AlarmManager.setExactAndAllowWhileIdle].
     *
     * @param intervalMillis Desired cadence in milliseconds (default 90 seconds; clamped to >= 60 seconds).
     * @return `true` if scheduled with [AlarmManager.setExactAndAllowWhileIdle], `false` if exact alarm
     *   permission is missing and scheduling fell back to an inexact idle-allowed alarm.
     */
    fun start(intervalMillis: Long = DEFAULT_INTERVAL_MILLIS): Boolean {
        val safeInterval = intervalMillis.coerceAtLeast(MIN_INTERVAL_MILLIS)
        backend.setActive(active = true, intervalMillis = safeInterval)
        return scheduleNext(safeInterval)
    }

    /**
     * Schedules the next single wake-up trigger if polling is currently active.
     *
     * Called on initial [start], on every alarm tick from [FollowerPollReceiver] to reschedule
     * itself, and on service restart / task removal to guarantee a live alarm remains armed.
     *
     * @return `true` if scheduled via [AlarmManager.setExactAndAllowWhileIdle], `false` otherwise.
     */
    fun scheduleNext(intervalMillis: Long = getIntervalMillis()): Boolean {
        if (!isScheduled()) return false

        val safeInterval = intervalMillis.coerceAtLeast(MIN_INTERVAL_MILLIS)
        val triggerAtElapsed = backend.elapsedRealtime() + safeInterval

        return if (backend.canScheduleExactAlarms()) {
            try {
                backend.scheduleExactAndAllowWhileIdle(triggerAtElapsed)
                true
            } catch (_: SecurityException) {
                logWarn("Exact alarm permission denied; falling back to inexact idle alarm")
                backend.scheduleInexactAndAllowWhileIdle(triggerAtElapsed)
                false
            }
        } else {
            logWarn("SCHEDULE_EXACT_ALARM not granted; falling back to setAndAllowWhileIdle")
            backend.scheduleInexactAndAllowWhileIdle(triggerAtElapsed)
            false
        }
    }

    /**
     * Re-arms the next alarm trigger using the persisted interval if periodic polling is active.
     * Useful on service restarts or task removal where an earlier alarm may have been cleared.
     */
    fun ensureScheduled(): Boolean {
        if (!isScheduled()) return false
        return scheduleNext(getIntervalMillis())
    }

    /**
     * Stops periodic polling and cancels any pending alarm trigger.
     */
    fun stop() {
        backend.setActive(active = false, intervalMillis = getIntervalMillis())
        backend.cancelPendingAlarm()
    }

    private class AndroidAlarmSchedulerBackend(
        private val context: Context,
    ) : AlarmSchedulerBackend {
        private val alarmManager: AlarmManager?
            get() = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager

        private val prefs by lazy {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        }

        override fun isActive(): Boolean = prefs.getBoolean(KEY_ACTIVE, false)

        override fun setActive(active: Boolean, intervalMillis: Long) {
            prefs.edit {
                putBoolean(KEY_ACTIVE, active)
                putLong(KEY_INTERVAL_MS, intervalMillis)
            }
        }

        override fun getIntervalMillis(): Long =
            prefs.getLong(KEY_INTERVAL_MS, DEFAULT_INTERVAL_MILLIS)

        override fun canScheduleExactAlarms(): Boolean =
            alarmManager?.canScheduleExactAlarms() == true

        override fun elapsedRealtime(): Long = SystemClock.elapsedRealtime()

        override fun scheduleExactAndAllowWhileIdle(triggerAtElapsedMillis: Long) {
            val manager = alarmManager ?: run {
                Log.e(TAG, "AlarmManager unavailable; cannot schedule exact follower poll")
                return
            }
            manager.setExactAndAllowWhileIdle(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                triggerAtElapsedMillis,
                buildPendingIntent(),
            )
        }

        override fun scheduleInexactAndAllowWhileIdle(triggerAtElapsedMillis: Long) {
            val manager = alarmManager ?: run {
                Log.e(TAG, "AlarmManager unavailable; cannot schedule inexact follower poll")
                return
            }
            manager.setAndAllowWhileIdle(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                triggerAtElapsedMillis,
                buildPendingIntent(),
            )
        }

        override fun cancelPendingAlarm() {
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

        override fun createExactAlarmSettingsIntent(): Intent = Intent(
            Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
            Uri.fromParts("package", context.packageName, null),
        )

        private fun buildBroadcastIntent(): Intent =
            Intent(context, FollowerPollReceiver::class.java).setAction(ACTION_POLL_TICK)

        private fun buildPendingIntent(): PendingIntent = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_POLL,
            buildBroadcastIntent(),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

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
