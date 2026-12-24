package com.neon.ascent.core.domain.glucose

import com.neon.ascent.core.domain.alarm.AlarmReason
import kotlinx.coroutines.flow.Flow

/**
 * Snapshot of OS-level reliability settings required for background glucose monitoring and alarms.
 */
data class GlucoseSystemHealth(
    val isBatteryOptimizationExempt: Boolean = true,
    val canScheduleExactAlarms: Boolean = true,
    val isUrgentLowChannelHealthy: Boolean = true,
    val isStandardAlarmChannelHealthy: Boolean = true,
) {
    val allHealthy: Boolean
        get() = isBatteryOptimizationExempt &&
            canScheduleExactAlarms &&
            isUrgentLowChannelHealthy &&
            isStandardAlarmChannelHealthy
}

/**
 * Domain boundary for controlling the background Dexcom Share follower service and active alarms.
 */
interface GlucoseFollowerController {
    /** Emits `true` when background glucose monitoring is enabled. */
    val isFollowing: Flow<Boolean>

    /** Enables and starts background glucose monitoring. */
    suspend fun startFollowing()

    /** Disables and stops background glucose monitoring. */
    suspend fun stopFollowing()

    /**
     * Snoozes the currently active alarm in the background service for [minutes] minutes.
     *
     * When [accountId] is supplied in multi-account mode, only that account's alarm is snoozed.
     */
    suspend fun snoozeAlarm(
        minutes: Int,
        reason: AlarmReason? = null,
        accountId: String? = null,
    )

    /**
     * Forces a high-priority test alarm notification through the background service
     * even without live glucose data.
     */
    suspend fun triggerTestAlarm(reason: AlarmReason = AlarmReason.URGENT_LOW)

    /**
     * Persists the polling cadence in seconds and immediately re-arms the background scheduler
     * if monitoring is currently active.
     */
    suspend fun updatePollingIntervalSeconds(seconds: Int) {}

    /**
     * Persists a custom Urgent Low alarm sound URI (`null` for system default) and ensures its
     * notification channel is registered with that sound.
     */
    suspend fun updateUrgentLowSoundUri(uri: String?) {}

    /**
     * Persists a custom standard alarm sound URI (`null` for system default) for High / Low /
     * No-Data alerts and ensures its notification channel is registered with that sound.
     */
    suspend fun updateStandardAlarmSoundUri(uri: String?) {}

    /** Inspects current battery optimization, exact alarm, and notification channel health. */
    suspend fun inspectSystemHealth(): GlucoseSystemHealth = GlucoseSystemHealth()

    /** Prompts the user to exempt the app from Android battery optimizations / Doze. */
    fun requestBatteryOptimizationExemption() {}

    /** Opens Android's Alarms & Reminders permission screen for `SCHEDULE_EXACT_ALARM`. */
    fun openExactAlarmSettings() {}

    /** Opens Android's system notification channel settings for the Urgent Low or Standard alarm channel. */
    fun openAlarmChannelSettings(isUrgentLow: Boolean = true) {}
}
