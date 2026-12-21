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
 * Receives exact alarm ticks from [ExactAlarmScheduler], reschedules the next tick,
 * and wakes the follower foreground service to perform a glucose poll and alarm evaluation.
 */
@AndroidEntryPoint
class FollowerPollReceiver : BroadcastReceiver() {

    @Inject
    lateinit var exactAlarmScheduler: ExactAlarmScheduler

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ExactAlarmScheduler.ACTION_POLL_TICK -> {
                if (!exactAlarmScheduler.isScheduled()) {
                    Log.d(TAG, "Ignoring poll tick because scheduler is stopped")
                    return
                }

                // Reschedule first so the cadence survives even if service wake fails.
                exactAlarmScheduler.scheduleNext()
                wakeFollowerService(context)
            }

            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED -> {
                if (exactAlarmScheduler.isScheduled()) {
                    Log.i(TAG, "Exact alarm permission changed; refreshing follower schedule")
                    exactAlarmScheduler.scheduleNext()
                }
            }
        }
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

    private companion object {
        const val TAG = "FollowerPollReceiver"
    }
}
