package com.neon.ascent.follower

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.util.Log
import com.neon.ascent.core.data.datastore.FollowerPreferencesDataStore
import com.neon.ascent.core.domain.alarm.AlarmReason
import com.neon.ascent.core.domain.glucose.GlucoseAlarmPreferences
import com.neon.ascent.core.domain.glucose.GlucoseFollowerController
import com.neon.ascent.core.domain.glucose.GlucoseSystemHealth
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Coordinates user-facing start/stop control, sound/polling settings, reliability intents,
 * and process-restart recovery for [FollowerService].
 */
@Singleton
class FollowerController @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val followerPreferencesDataStore: FollowerPreferencesDataStore,
    private val batteryOptimizationHelper: BatteryOptimizationHelper,
    private val exactAlarmScheduler: ExactAlarmScheduler,
    private val glucoseNotificationChannels: GlucoseNotificationChannels,
) : GlucoseFollowerController {

    private val controllerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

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

    override suspend fun snoozeAlarm(
        minutes: Int,
        reason: AlarmReason?,
        accountId: String?,
    ) {
        val clampedMinutes = minutes.coerceAtLeast(1)
        if (!followerPreferencesDataStore.glucoseFollowerEnabled.first()) return
        FollowerService.snooze(
            context = context,
            minutes = clampedMinutes,
            reason = reason,
            accountId = accountId,
        )
    }

    override suspend fun triggerTestAlarm(reason: AlarmReason) {
        val sounds = followerPreferencesDataStore.alarmSounds.first()
        glucoseNotificationChannels.ensureAlarmChannels(sounds)
        FollowerService.triggerTestAlarm(context = context, reason = reason)
    }

    override suspend fun updatePollingIntervalSeconds(seconds: Int) {
        val clampedSeconds = seconds.coerceAtLeast(GlucoseAlarmPreferences.MIN_POLLING_INTERVAL_SECONDS)
        followerPreferencesDataStore.setPollingIntervalSeconds(clampedSeconds)
        if (followerPreferencesDataStore.glucoseFollowerEnabled.first() || exactAlarmScheduler.isScheduled()) {
            exactAlarmScheduler.start(intervalMillis = clampedSeconds * 1_000L)
        }
    }

    override suspend fun updateUrgentLowSoundUri(uri: String?) {
        followerPreferencesDataStore.setUrgentLowSoundUri(uri)
        val sounds = followerPreferencesDataStore.alarmSounds.first()
        glucoseNotificationChannels.ensureAlarmChannels(sounds)
    }

    override suspend fun updateStandardAlarmSoundUri(uri: String?) {
        followerPreferencesDataStore.setStandardAlarmSoundUri(uri)
        val sounds = followerPreferencesDataStore.alarmSounds.first()
        glucoseNotificationChannels.ensureAlarmChannels(sounds)
    }

    override suspend fun inspectSystemHealth(): GlucoseSystemHealth {
        val sounds = followerPreferencesDataStore.alarmSounds.first()
        glucoseNotificationChannels.ensureAlarmChannels(sounds)
        return GlucoseSystemHealth(
            isBatteryOptimizationExempt = batteryOptimizationHelper.isIgnoringBatteryOptimizations(),
            canScheduleExactAlarms = exactAlarmScheduler.canScheduleExactAlarms(),
            isUrgentLowChannelHealthy = glucoseNotificationChannels.isUrgentLowChannelHealthy(sounds),
            isStandardAlarmChannelHealthy = glucoseNotificationChannels.isStandardAlarmChannelHealthy(sounds),
        )
    }

    override fun requestBatteryOptimizationExemption() {
        batteryOptimizationHelper.requestIgnoreBatteryOptimizations(context)
    }

    override fun openExactAlarmSettings() {
        startActivitySafely(exactAlarmScheduler.createExactAlarmSettingsIntent())
    }

    override fun openAlarmChannelSettings(isUrgentLow: Boolean) {
        controllerScope.launch {
            val sounds = followerPreferencesDataStore.alarmSounds.first()
            glucoseNotificationChannels.ensureAlarmChannels(sounds)
            val channelId = if (isUrgentLow) {
                GlucoseNotificationChannels.channelIdForUrgentLow(sounds.urgentLowSoundUri)
            } else {
                GlucoseNotificationChannels.channelIdForStandardAlarm(sounds.standardAlarmSoundUri)
            }
            startActivitySafely(
                glucoseNotificationChannels.createChannelSettingsIntent(
                    context = context,
                    channelId = channelId,
                ),
            )
        }
    }

    /**
     * Enables persistent glucose monitoring:
     * 1. Persists `glucose_follower_enabled = true` in DataStore.
     * 2. Requests battery optimization exemption if not already granted.
     * 3. Starts [FollowerService] and schedules exact polling alarms using the configured cadence.
     */
    suspend fun startFollower(launchContext: Context = context) {
        followerPreferencesDataStore.setGlucoseFollowerEnabled(true)
        val sounds = followerPreferencesDataStore.alarmSounds.first()
        glucoseNotificationChannels.ensureAlarmChannels(sounds)
        batteryOptimizationHelper.requestIgnoreBatteryOptimizations(launchContext)
        val intervalMillis = currentPollingIntervalMillis()
        exactAlarmScheduler.start(intervalMillis = intervalMillis)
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
        val sounds = followerPreferencesDataStore.alarmSounds.first()
        glucoseNotificationChannels.ensureAlarmChannels(sounds)
        exactAlarmScheduler.start(intervalMillis = currentPollingIntervalMillis())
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

    private suspend fun currentPollingIntervalMillis(): Long {
        val seconds = followerPreferencesDataStore.pollingIntervalSeconds.first()
            .coerceAtLeast(GlucoseAlarmPreferences.MIN_POLLING_INTERVAL_SECONDS)
        return seconds * 1_000L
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

    private fun startActivitySafely(intent: Intent) {
        try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "No system activity available for intent ${intent.action}", e)
        } catch (e: SecurityException) {
            Log.w(TAG, "SecurityException launching intent ${intent.action}", e)
        }
    }

    private companion object {
        const val TAG = "FollowerController"
    }
}
