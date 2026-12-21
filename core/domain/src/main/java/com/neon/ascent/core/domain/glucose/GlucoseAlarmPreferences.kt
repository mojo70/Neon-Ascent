package com.neon.ascent.core.domain.glucose

import com.neon.ascent.core.domain.alarm.AlarmRule
import kotlinx.coroutines.flow.Flow

/**
 * Domain boundary for observing and persisting glucose alarm configuration.
 */
interface GlucoseAlarmPreferences {
    /** Emits the persisted [AlarmRule]. */
    val alarmRule: Flow<AlarmRule>

    /** Emits the default snooze duration in minutes. */
    val snoozeMinutes: Flow<Int>

    /** Persists an updated [AlarmRule]. */
    suspend fun setAlarmRule(rule: AlarmRule)

    /** Persists the default snooze duration in minutes. */
    suspend fun setSnoozeMinutes(minutes: Int)
}
