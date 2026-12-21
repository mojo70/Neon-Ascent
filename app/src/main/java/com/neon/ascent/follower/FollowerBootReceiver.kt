package com.neon.ascent.follower

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.neon.ascent.core.data.datastore.FollowerPreferencesDataStore
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Restarts [FollowerService] after device reboot (or app update) when the persisted
 * [FollowerPreferencesDataStore.glucoseFollowerEnabled] flag indicates monitoring should be active.
 */
@AndroidEntryPoint
class FollowerBootReceiver : BroadcastReceiver() {

    @Inject
    lateinit var followerPreferencesDataStore: FollowerPreferencesDataStore

    @Inject
    lateinit var exactAlarmScheduler: ExactAlarmScheduler

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action !in SUPPORTED_ACTIONS) return

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val shouldRun = followerPreferencesDataStore.glucoseFollowerEnabled.first()
                if (shouldRun) {
                    Log.i(TAG, "Restarting FollowerService after $action")
                    exactAlarmScheduler.start()
                    try {
                        FollowerService.start(context)
                    } catch (e: IllegalStateException) {
                        Log.e(TAG, "Unable to start FollowerService directly on boot", e)
                    } catch (e: SecurityException) {
                        Log.e(TAG, "Missing permission to start FollowerService on boot", e)
                    }
                } else {
                    Log.d(TAG, "Skipping FollowerService restart after $action (not enabled)")
                }
            } catch (e: Throwable) {
                Log.e(TAG, "Failed to check follower state on $action", e)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private companion object {
        const val TAG = "FollowerBootReceiver"
        const val ACTION_QUICKBOOT_POWERON = "android.intent.action.QUICKBOOT_POWERON"
        const val ACTION_HTC_QUICKBOOT_POWERON = "com.htc.intent.action.QUICKBOOT_POWERON"

        val SUPPORTED_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            ACTION_QUICKBOOT_POWERON,
            ACTION_HTC_QUICKBOOT_POWERON,
            Intent.ACTION_MY_PACKAGE_REPLACED,
        )
    }
}
