package com.neon.ascent.core.domain.glucose

import com.neon.ascent.core.domain.alarm.AlarmRule
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * Custom alarm sound URIs (as strings) for the two glucose alert tiers.
 *
 * A `null` URI indicates the system default tone for that tier.
 *
 * @property urgentLowSoundUri Sound URI used for [com.neon.ascent.core.domain.alarm.AlarmReason.URGENT_LOW].
 * @property standardAlarmSoundUri Sound URI used for all other glucose alarms
 *   (High, Low, No-Data, Rapid Rise, Rapid Fall).
 */
data class GlucoseAlarmSounds(
    val urgentLowSoundUri: String? = null,
    val standardAlarmSoundUri: String? = null,
)

/**
 * Domain boundary for observing and persisting glucose alarm and polling configuration.
 */
interface GlucoseAlarmPreferences {
    /** Emits the persisted [AlarmRule]. */
    val alarmRule: Flow<AlarmRule>

    /** Emits the default snooze duration in minutes. */
    val snoozeMinutes: Flow<Int>

    /** Emits the configured sound URIs for Urgent Low vs. other glucose alarms. */
    val alarmSounds: Flow<GlucoseAlarmSounds>
        get() = flowOf(GlucoseAlarmSounds())

    /** Emits the configured background polling interval in seconds. */
    val pollingIntervalSeconds: Flow<Int>
        get() = flowOf(DEFAULT_POLLING_INTERVAL_SECONDS)

    /** Persists an updated [AlarmRule]. */
    suspend fun setAlarmRule(rule: AlarmRule)

    /** Persists the default snooze duration in minutes. */
    suspend fun setSnoozeMinutes(minutes: Int)

    /** Persists the sound URI for Urgent Low alerts (`null` restores system default). */
    suspend fun setUrgentLowSoundUri(uri: String?) {}

    /** Persists the sound URI for High / Low / No-Data alerts (`null` restores system default). */
    suspend fun setStandardAlarmSoundUri(uri: String?) {}

    /** Persists the background polling interval in seconds (clamped to >= [MIN_POLLING_INTERVAL_SECONDS]). */
    suspend fun setPollingIntervalSeconds(seconds: Int) {}

    companion object {
        const val DEFAULT_SNOOZE_MINUTES = 15
        const val DEFAULT_POLLING_INTERVAL_SECONDS = 90
        const val MIN_POLLING_INTERVAL_SECONDS = 60

        val SNOOZE_OPTIONS_MINUTES = listOf(5, 10, 15, 30, 60)
        val POLLING_INTERVAL_OPTIONS_SECONDS = listOf(60, 90, 120, 300)
    }
}
