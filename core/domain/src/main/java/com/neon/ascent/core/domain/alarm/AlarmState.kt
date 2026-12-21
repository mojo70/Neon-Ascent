package com.neon.ascent.core.domain.alarm

/**
 * Lifecycle state of the glucose alarm state machine.
 */
sealed class AlarmState {
    /** No alarm condition is currently active or snoozed. */
    data object Idle : AlarmState()

    /**
     * An alarm condition is currently active.
     *
     * @property reason The active trigger condition.
     * @property since Epoch timestamp in milliseconds (UTC) when this alarm became active.
     */
    data class Active(
        val reason: AlarmReason,
        val since: Long,
    ) : AlarmState()

    /**
     * An alarm was temporarily silenced by the user.
     *
     * @property until Epoch timestamp in milliseconds (UTC) when the snooze expires.
     * @property previousReason The alarm condition that was active when snoozed.
     */
    data class Snoozed(
        val until: Long,
        val previousReason: AlarmReason,
    ) : AlarmState()
}
