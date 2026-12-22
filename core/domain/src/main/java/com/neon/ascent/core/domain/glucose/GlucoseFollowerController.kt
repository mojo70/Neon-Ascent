package com.neon.ascent.core.domain.glucose

import com.neon.ascent.core.domain.alarm.AlarmReason
import kotlinx.coroutines.flow.Flow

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
     */
    suspend fun snoozeAlarm(minutes: Int, reason: AlarmReason? = null)

    /**
     * Forces a high-priority test alarm notification through the background service
     * even without live glucose data.
     */
    suspend fun triggerTestAlarm(reason: AlarmReason = AlarmReason.URGENT_LOW)
}
