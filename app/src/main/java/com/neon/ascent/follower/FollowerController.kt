package com.neon.ascent.follower

import android.content.Context
import android.util.Log
import com.neon.ascent.core.data.datastore.FollowerPreferencesDataStore
import com.neon.ascent.core.domain.alarm.AlarmReason
import com.neon.ascent.core.domain.glucose.GlucoseFollowerController
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Coordinates user-facing start/stop control and process-restart recovery for [FollowerService].
 */
@Singleton
class FollowerController @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val followerPreferencesDataStore: FollowerPreferencesDataStore,
    private val batteryOptimizationHelper: BatteryOptimizationHelper,
    private val exactAlarmScheduler: ExactAlarmScheduler,
) : GlucoseFollowerController {

    /** Observable DataStore flag (`glucose_follower_enabled`) indicating whether monitoring is enabled. */
    val isEnabled: Flow<Boolean> = followerPreferencesDataStore.glucoseFollowerEnabled

    override val isFollowing: Flow<Boolean>
        get() = isEnabled

    override suspend fun startFollowing() {
        startFollower()
    }

    override suspend fun stopFollowing() {
        stopFollower()
    }

    override suspend fun snoozeAlarm(minutes: Int, reason: AlarmReason?) {
        val clampedMinutes = minutes.coerceAtLeast(1)
        if (!followerPreferencesDataStore.glucoseFollowerEnabled.first()) return
        FollowerService.snooze(context = context, minutes = clampedMinutes, reason = reason)
    }

    override suspend fun triggerTestAlarm(reason: AlarmReason) {
        FollowerService.triggerTestAlarm(context = context, reason = reason)
    }

    /**
     * Enables persistent glucose monitoring:
     * 1. Persists `glucose_follower_enabled = true` in DataStore.
     * 2. Requests battery optimization exemption if not already granted.
     * 3. Starts [FollowerService] and schedules exact polling alarms.
     */
    suspend fun startFollower(launchContext: Context = context) {
        followerPreferencesDataStore.setGlucoseFollowerEnabled(true)
        batteryOptimizationHelper.requestIgnoreBatteryOptimizations(launchContext)
        exactAlarmScheduler.start()
        startServiceSafely()
    }

    /**
     * Disables glucose monitoring, cancels exact alarms, and stops [FollowerService].
     */
    suspend fun stopFollower() {
        followerPreferencesDataStore.setGlucoseFollowerEnabled(false)
        exactAlarmScheduler.stop()
        FollowerService.stop(context)
    }

    /**
     * Re-starts [FollowerService] and exact alarms if `glucose_follower_enabled` is `true`
     * (for example, after process death or app cold start).
     */
    suspend fun restoreIfEnabled() {
        if (!followerPreferencesDataStore.glucoseFollowerEnabled.first()) return
        exactAlarmScheduler.start()
        startServiceSafely()
    }

    /**
     * Re-checks battery optimization exemption when the user returns to a foreground Activity
     * while glucose monitoring is enabled, prompting again if needed after the cooldown window.
     */
    suspend fun recheckBatteryOptimizationIfEnabled(
        launchContext: Context,
    ): BatteryOptimizationRecheckResult? {
        if (!followerPreferencesDataStore.glucoseFollowerEnabled.first()) return null
        return batteryOptimizationHelper.recheckAndPromptIfNeeded(launchContext = launchContext)
    }

    private fun startServiceSafely() {
        try {
            FollowerService.start(context)
        } catch (e: IllegalStateException) {
            Log.e(TAG, "Unable to start FollowerService in current lifecycle state", e)
        } catch (e: SecurityException) {
            Log.e(TAG, "Missing permission to start FollowerService", e)
        }
    }

    private companion object {
        const val TAG = "FollowerController"
    }
}
