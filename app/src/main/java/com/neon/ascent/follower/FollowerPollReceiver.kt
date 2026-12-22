package com.neon.ascent.follower

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Receives exact alarm ticks from [ExactAlarmScheduler], immediately reschedules the next tick,
 * and wakes [FollowerService] to perform a glucose poll and alarm evaluation.
 */
@AndroidEntryPoint
class FollowerPollReceiver : BroadcastReceiver() {

    @Inject
    lateinit var exactAlarmScheduler: ExactAlarmScheduler

    override fun onReceive(context: Context, intent: Intent) {
        handlePollBroadcast(
            action = intent.action,
            scheduler = exactAlarmScheduler,
            onWakeService = { wakeFollowerService(context) },
        )
    }

    private fun wakeFollowerService(context: Context) {
        val serviceIntent = Intent(context, FollowerService::class.java).apply {
            action = ExactAlarmScheduler.ACTION_FOLLOWER_POLL
        }
        try {
            ContextCompat.startForegroundService(context, serviceIntent)
        } catch (e: IllegalStateException) {
            Log.e(TAG, "Unable to start FollowerService from background", e)
        } catch (e: SecurityException) {
            Log.e(TAG, "Missing permission to start FollowerService", e)
        }
    }

    internal companion object {
        private const val TAG = "FollowerPollReceiver"

        fun handlePollBroadcast(
            action: String?,
            scheduler: ExactAlarmScheduler,
            onWakeService: () -> Unit,
        ) {
            when (action) {
                ExactAlarmScheduler.ACTION_POLL_TICK -> {
                    if (!scheduler.isScheduled()) {
                        runCatching { Log.d(TAG, "Ignoring poll tick because scheduler is stopped") }
                        return
                    }

                    // Reschedule first so the Doze cadence survives even if service wake fails.
                    scheduler.scheduleNext()
                    onWakeService()
                }

                AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED -> {
                    if (scheduler.isScheduled()) {
                        runCatching { Log.i(TAG, "Exact alarm permission changed; refreshing follower schedule") }
                        scheduler.scheduleNext()
                    }
                }
            }
        }
    }
}
