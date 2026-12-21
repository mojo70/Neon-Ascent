package com.neon.ascent.core.domain.alarm

import com.neon.ascent.core.domain.glucose.GlucoseReading

/**
 * Pure domain state machine that evaluates blood glucose readings against an [AlarmRule]
 * and produces deterministic [AlarmDecision] transitions.
 */
class AlarmEngine {

    /**
     * Evaluates the latest glucose reading and current alarm state against [rule] at timestamp [now].
     *
     * Evaluation priority:
     * 1. Disabled rule -> [AlarmState.Idle], no notification.
     * 2. Missing or stale reading (`latest == null` or `now - latest.timestamp > noDataTimeoutMinutes`) -> [AlarmReason.NO_DATA].
     * 3. `latest.value <= rule.urgentLowThreshold` -> [AlarmReason.URGENT_LOW].
     * 4. `latest.value <= rule.lowThreshold` -> [AlarmReason.LOW].
     * 5. `latest.value >= rule.highThreshold` -> [AlarmReason.HIGH].
     * 6. Otherwise -> [AlarmState.Idle].
     *
     * State transitions:
     * - Entering a new [AlarmReason] transitions to [AlarmState.Active] with `shouldNotify = true`.
     * - Remaining in the same [AlarmReason] debounces notifications (`shouldNotify = false`) while preserving `since`.
     * - While [AlarmState.Snoozed], notifications stay suppressed for the snoozed reason until `now >= until`,
     *   after which a persisting condition re-activates and notifies. A different triggered reason breaks snooze immediately.
     * - Clearing all alarm conditions transitions any state back to [AlarmState.Idle].
     *
     * @param latest Most recent glucose reading, or `null` if no reading exists.
     * @param history Recent glucose readings for trend/rate-of-change evaluation.
     * @param rule Threshold and enablement configuration.
     * @param currentState Current alarm state before this evaluation.
     * @param now Current epoch timestamp in milliseconds (UTC).
     * @return [AlarmDecision] containing the next [AlarmState], notification flag, message, and priority hint.
     */
    fun evaluate(
        latest: GlucoseReading?,
        history: List<GlucoseReading> = emptyList(),
        rule: AlarmRule,
        currentState: AlarmState,
        now: Long = System.currentTimeMillis(),
    ): AlarmDecision {
        if (!rule.enabled) {
            return idleDecision()
        }

        val triggeredReason = detectReason(
            latest = latest,
            history = history,
            rule = rule,
            now = now,
        ) ?: return idleDecision()

        return when (currentState) {
            is AlarmState.Idle -> activate(
                reason = triggeredReason,
                latest = latest,
                rule = rule,
                now = now,
            )

            is AlarmState.Active -> {
                if (currentState.reason == triggeredReason) {
                    AlarmDecision(
                        state = currentState,
                        shouldNotify = false,
                        message = formatMessage(triggeredReason, latest, rule),
                        notificationPriority = priorityFor(triggeredReason),
                    )
                } else {
                    activate(
                        reason = triggeredReason,
                        latest = latest,
                        rule = rule,
                        now = now,
                    )
                }
            }

            is AlarmState.Snoozed -> {
                val snoozeExpired = now >= currentState.until
                val reasonChanged = triggeredReason != currentState.previousReason
                if (snoozeExpired || reasonChanged) {
                    activate(
                        reason = triggeredReason,
                        latest = latest,
                        rule = rule,
                        now = now,
                    )
                } else {
                    AlarmDecision(
                        state = currentState,
                        shouldNotify = false,
                        message = "",
                        notificationPriority = NotificationPriority.NORMAL,
                    )
                }
            }
        }
    }

    private fun detectReason(
        latest: GlucoseReading?,
        history: List<GlucoseReading>,
        rule: AlarmRule,
        now: Long,
    ): AlarmReason? {
        val timeoutMillis = rule.noDataTimeoutMinutes * MILLIS_PER_MINUTE
        if (latest == null || now - latest.timestamp > timeoutMillis) {
            return AlarmReason.NO_DATA
        }

        return when {
            latest.value <= rule.urgentLowThreshold -> AlarmReason.URGENT_LOW
            latest.value <= rule.lowThreshold -> AlarmReason.LOW
            latest.value >= rule.highThreshold -> AlarmReason.HIGH
            else -> detectRapidChange(history)
        }
    }

    @Suppress("UNUSED_PARAMETER")
    private fun detectRapidChange(history: List<GlucoseReading>): AlarmReason? = null

    private fun activate(
        reason: AlarmReason,
        latest: GlucoseReading?,
        rule: AlarmRule,
        now: Long,
    ): AlarmDecision = AlarmDecision(
        state = AlarmState.Active(reason = reason, since = now),
        shouldNotify = true,
        message = formatMessage(reason, latest, rule),
        notificationPriority = priorityFor(reason),
    )

    private fun idleDecision(): AlarmDecision = AlarmDecision(
        state = AlarmState.Idle,
        shouldNotify = false,
        message = "",
        notificationPriority = NotificationPriority.NORMAL,
    )

    private fun priorityFor(reason: AlarmReason): NotificationPriority = when (reason) {
        AlarmReason.URGENT_LOW -> NotificationPriority.MAX
        AlarmReason.LOW,
        AlarmReason.HIGH,
        AlarmReason.RAPID_RISE,
        AlarmReason.RAPID_FALL,
        -> NotificationPriority.HIGH

        AlarmReason.NO_DATA -> NotificationPriority.NORMAL
    }

    private fun formatMessage(
        reason: AlarmReason,
        latest: GlucoseReading?,
        rule: AlarmRule,
    ): String = when (reason) {
        AlarmReason.NO_DATA -> if (latest == null) {
            "No glucose data available"
        } else {
            "No glucose data for over ${rule.noDataTimeoutMinutes} min"
        }

        AlarmReason.URGENT_LOW -> "Urgent low glucose: ${latest?.value} mg/dL"
        AlarmReason.LOW -> "Low glucose: ${latest?.value} mg/dL"
        AlarmReason.HIGH -> "High glucose: ${latest?.value} mg/dL"
        AlarmReason.RAPID_RISE -> "Glucose rising rapidly: ${latest?.value} mg/dL"
        AlarmReason.RAPID_FALL -> "Glucose falling rapidly: ${latest?.value} mg/dL"
    }

    private companion object {
        const val MILLIS_PER_MINUTE = 60_000L
    }
}
