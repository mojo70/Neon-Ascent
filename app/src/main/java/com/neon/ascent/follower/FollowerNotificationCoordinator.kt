package com.neon.ascent.follower

import com.neon.ascent.core.domain.alarm.AlarmDecision
import com.neon.ascent.core.domain.alarm.AlarmEngine
import com.neon.ascent.core.domain.alarm.AlarmReason
import com.neon.ascent.core.domain.alarm.AlarmRule
import com.neon.ascent.core.domain.alarm.AlarmState
import com.neon.ascent.core.domain.alarm.NotificationPriority
import com.neon.ascent.core.domain.glucose.GlucoseReading
import com.neon.ascent.core.domain.glucose.GlucoseRefreshFailureReason
import com.neon.ascent.core.domain.glucose.GlucoseRefreshResult
import com.neon.ascent.core.domain.glucose.Trend
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Specification for the ongoing foreground status notification (always updated in place on
 * [FollowerService.STATUS_NOTIFICATION_ID] using [GlucoseNotificationChannels.CHANNEL_GLUCOSE_STATUS]).
 */
internal data class StatusNotificationSpec(
    val notificationId: Int = FollowerService.STATUS_NOTIFICATION_ID,
    val channelId: String = GlucoseNotificationChannels.CHANNEL_GLUCOSE_STATUS,
    val title: String,
    val contentText: String,
    val readingTimestampMillis: Long?,
)

/**
 * Specification for a high-priority alarm notification posted on
 * [FollowerService.ALARM_NOTIFICATION_ID] using [GlucoseNotificationChannels.CHANNEL_GLUCOSE_ALARM].
 */
internal data class AlarmNotificationSpec(
    val notificationId: Int = FollowerService.ALARM_NOTIFICATION_ID,
    val channelId: String = GlucoseNotificationChannels.CHANNEL_GLUCOSE_ALARM,
    val title: String,
    val body: String,
    val priority: NotificationPriority,
    val useFullScreenIntent: Boolean,
    val snoozeReason: AlarmReason?,
    val isTestAlarm: Boolean = false,
    val accountId: String? = null,
)

/** Action to perform on [FollowerService.ALARM_NOTIFICATION_ID] without disturbing the status notification. */
internal sealed interface AlarmNotificationAction {
    /** Post or update the high-priority alarm notification. */
    data class Post(val spec: AlarmNotificationSpec) : AlarmNotificationAction

    /** Cancel ONLY [FollowerService.ALARM_NOTIFICATION_ID] (status notification remains active). */
    data object Cancel : AlarmNotificationAction

    /** Same alarm reason remains active (debounced) — do not re-alert or cancel. */
    data object NoChange : AlarmNotificationAction
}

/** Combined notification update plan returned by [FollowerNotificationCoordinator]. */
internal data class FollowerNotificationPlan(
    val statusUpdate: StatusNotificationSpec,
    val alarmAction: AlarmNotificationAction,
)

/**
 * Coordinates [AlarmEngine] state transitions, notification snooze state, status formatting,
 * and alarm notification actions for [FollowerService].
 *
 * Kept free of Android framework dependencies so every transition (in-place status updates,
 * full-screen urgent low alarms, snooze suppression, alarm-only cancellation on clear, and
 * test alarm delivery without live data) is directly unit-testable.
 */
internal class FollowerNotificationCoordinator(
    private val alarmEngine: AlarmEngine = AlarmEngine(),
    private val zoneId: ZoneId = ZoneId.systemDefault(),
) {
    var currentState: AlarmState = AlarmState.Idle
        private set

    var lastDecisionMessage: String = ""
        private set

    var lastPollResult: GlucoseRefreshResult? = null
        private set

    /**
     * Seeds [currentState] from a persisted [AlarmState.Snoozed] after process death or service
     * restart without overwriting an already-active or longer-lived alarm state.
     */
    fun restoreSnoozedState(
        snoozed: AlarmState.Snoozed,
        now: Long,
    ) {
        if (snoozed.until <= now) return
        val existing = currentState
        if (existing is AlarmState.Idle ||
            (existing is AlarmState.Snoozed && snoozed.until > existing.until)
        ) {
            currentState = snoozed
            lastDecisionMessage = ""
        }
    }

    /**
     * Evaluates the latest [reading] and [rule] against [currentState] and produces the exact
     * status notification update (same ID) and alarm notification action.
     */
    fun evaluate(
        reading: GlucoseReading?,
        rule: AlarmRule,
        now: Long,
        lastSuccessfulPollMillis: Long?,
        pollResult: GlucoseRefreshResult? = lastPollResult,
        urgentLowChannelId: String = GlucoseNotificationChannels.CHANNEL_GLUCOSE_ALARM,
        standardAlarmChannelId: String = GlucoseNotificationChannels.CHANNEL_GLUCOSE_ALARM_STANDARD,
        subjectLabel: String? = null,
        alarmNotificationId: Int = FollowerService.ALARM_NOTIFICATION_ID,
        accountId: String? = null,
    ): FollowerNotificationPlan {
        lastPollResult = pollResult
        val decision = alarmEngine.evaluate(
            latest = reading,
            rule = rule,
            currentState = currentState,
            now = now,
        )
        currentState = decision.state
        lastDecisionMessage = decision.message

        val statusSpec = buildStatusSpec(
            reading = reading,
            lastSuccessfulPollMillis = lastSuccessfulPollMillis,
            subjectLabel = subjectLabel,
        )

        val alarmAction = when {
            decision.shouldNotify -> AlarmNotificationAction.Post(
                buildAlarmSpec(
                    decision = decision,
                    reading = reading,
                    urgentLowChannelId = urgentLowChannelId,
                    standardAlarmChannelId = standardAlarmChannelId,
                    subjectLabel = subjectLabel,
                    alarmNotificationId = alarmNotificationId,
                    accountId = accountId,
                ),
            )

            decision.state is AlarmState.Idle || decision.state is AlarmState.Snoozed ->
                AlarmNotificationAction.Cancel

            else -> AlarmNotificationAction.NoChange
        }

        return FollowerNotificationPlan(
            statusUpdate = statusSpec,
            alarmAction = alarmAction,
        )
    }

    /**
     * Handles a snooze action from the alarm notification or UI.
     *
     * - For a real alarm, transitions [currentState] to [AlarmState.Snoozed] so subsequent
     *   [evaluate] calls suppress re-alerts for the same reason until snooze expiry, cancels ONLY
     *   [FollowerService.ALARM_NOTIFICATION_ID], and updates [FollowerService.STATUS_NOTIFICATION_ID]
     *   in place.
     * - For a test alarm (`isTestAlarm = true`), cancels ONLY [FollowerService.ALARM_NOTIFICATION_ID]
     *   without mutating the live [currentState].
     */
    fun snooze(
        reasonOverride: AlarmReason?,
        snoozeMinutes: Int,
        now: Long,
        isTestAlarm: Boolean,
        reading: GlucoseReading?,
        lastSuccessfulPollMillis: Long?,
        subjectLabel: String? = null,
    ): FollowerNotificationPlan {
        if (!isTestAlarm) {
            val targetReason = when (val state = currentState) {
                is AlarmState.Active -> state.reason
                is AlarmState.Snoozed -> state.previousReason
                AlarmState.Idle -> reasonOverride
            }

            if (targetReason != null) {
                val clampedMinutes = snoozeMinutes.coerceAtLeast(1)
                val until = now + (clampedMinutes * MILLIS_PER_MINUTE)
                currentState = AlarmState.Snoozed(
                    until = until,
                    previousReason = targetReason,
                )
                lastDecisionMessage = ""
            }
        }

        return FollowerNotificationPlan(
            statusUpdate = buildStatusSpec(
                reading = reading,
                lastSuccessfulPollMillis = lastSuccessfulPollMillis,
                subjectLabel = subjectLabel,
            ),
            alarmAction = AlarmNotificationAction.Cancel,
        )
    }

    /**
     * Builds the ongoing status notification spec for the current state (always targeting
     * [FollowerService.STATUS_NOTIFICATION_ID]).
     */
    fun buildStatusSpec(
        reading: GlucoseReading?,
        lastSuccessfulPollMillis: Long?,
        subjectLabel: String? = null,
    ): StatusNotificationSpec {
        val cleanSubject = subjectLabel?.trim()?.takeIf { it.isNotBlank() }
        val baseTitle = if (reading != null) {
            formatReadingTitle(reading)
        } else {
            "Glucose Follower"
        }
        val title = if (cleanSubject != null) "$baseTitle · $cleanSubject" else baseTitle

        val contentText = when (val state = currentState) {
            is AlarmState.Active -> lastDecisionMessage.ifBlank { "Alarm active: ${state.reason.name}" }
            is AlarmState.Snoozed -> "Alarm snoozed until ${formatClockTime(state.until)}"
            is AlarmState.Idle -> formatIdleStatusText(
                reading = reading,
                pollResult = lastPollResult,
                lastSuccessfulPollMillis = lastSuccessfulPollMillis,
            )
        }

        return StatusNotificationSpec(
            notificationId = FollowerService.STATUS_NOTIFICATION_ID,
            channelId = GlucoseNotificationChannels.CHANNEL_GLUCOSE_STATUS,
            title = title,
            contentText = contentText,
            readingTimestampMillis = reading?.timestamp,
        )
    }

    /**
     * Builds a forced high-priority test alarm notification spec that works even without live
     * glucose data and does not overwrite real [currentState].
     */
    fun createTestAlarmSpec(
        reason: AlarmReason = AlarmReason.URGENT_LOW,
        urgentLowChannelId: String = GlucoseNotificationChannels.CHANNEL_GLUCOSE_ALARM,
        standardAlarmChannelId: String = GlucoseNotificationChannels.CHANNEL_GLUCOSE_ALARM_STANDARD,
        subjectLabel: String? = null,
    ): AlarmNotificationSpec {
        val isUrgentLow = reason == AlarmReason.URGENT_LOW
        val cleanSubject = subjectLabel?.trim()?.takeIf { it.isNotBlank() }
        val baseTitle = when (reason) {
            AlarmReason.URGENT_LOW -> "TEST ALARM — URGENT LOW"
            AlarmReason.LOW -> "TEST ALARM — Low Glucose"
            AlarmReason.HIGH -> "TEST ALARM — High Glucose"
            AlarmReason.NO_DATA -> "TEST ALARM — No Glucose Data"
            AlarmReason.RAPID_RISE -> "TEST ALARM — Rapid Rise"
            AlarmReason.RAPID_FALL -> "TEST ALARM — Rapid Fall"
        }
        val title = if (cleanSubject != null) "$baseTitle ($cleanSubject)" else baseTitle
        val channelId = if (isUrgentLow) urgentLowChannelId else standardAlarmChannelId
        val body = if (isUrgentLow) {
            "Simulated urgent low alert (full-screen capable). Tap Dismiss to clear."
        } else {
            "Simulated standard glucose alert (High / Low / No-Data tone). Tap Dismiss to clear."
        }

        return AlarmNotificationSpec(
            notificationId = FollowerService.TEST_ALARM_NOTIFICATION_ID,
            channelId = channelId,
            title = title,
            body = body,
            priority = if (isUrgentLow) NotificationPriority.MAX else NotificationPriority.HIGH,
            useFullScreenIntent = isUrgentLow,
            snoozeReason = reason,
            isTestAlarm = true,
        )
    }

    private fun buildAlarmSpec(
        decision: AlarmDecision,
        reading: GlucoseReading?,
        urgentLowChannelId: String,
        standardAlarmChannelId: String,
        subjectLabel: String?,
        alarmNotificationId: Int,
        accountId: String?,
    ): AlarmNotificationSpec {
        val activeState = decision.state as? AlarmState.Active
        val reason = activeState?.reason
        val cleanSubject = subjectLabel?.trim()?.takeIf { it.isNotBlank() }
        val baseTitle = when (reason) {
            AlarmReason.URGENT_LOW -> "URGENT LOW GLUCOSE"
            AlarmReason.LOW -> "Low Glucose Alarm"
            AlarmReason.HIGH -> "High Glucose Alarm"
            AlarmReason.NO_DATA -> "No Glucose Data"
            AlarmReason.RAPID_RISE -> "Rapid Glucose Rise"
            AlarmReason.RAPID_FALL -> "Rapid Glucose Fall"
            null -> "Glucose Alarm"
        }
        val title = if (cleanSubject != null) "$baseTitle ($cleanSubject)" else baseTitle

        val body = buildString {
            append(decision.message.ifBlank { baseTitle })
            if (reading != null && reading.trend != Trend.None && reason != AlarmReason.NO_DATA) {
                append(" ")
                append(reading.trend.arrow)
            }
        }

        val isUrgentLow = reason == AlarmReason.URGENT_LOW ||
            decision.notificationPriority == NotificationPriority.MAX
        val channelId = if (isUrgentLow) urgentLowChannelId else standardAlarmChannelId

        return AlarmNotificationSpec(
            notificationId = alarmNotificationId,
            channelId = channelId,
            title = title,
            body = body,
            priority = decision.notificationPriority,
            useFullScreenIntent = isUrgentLow,
            snoozeReason = reason,
            isTestAlarm = false,
            accountId = accountId,
        )
    }

    private fun formatIdleStatusText(
        reading: GlucoseReading?,
        pollResult: GlucoseRefreshResult?,
        lastSuccessfulPollMillis: Long?,
    ): String {
        if (pollResult is GlucoseRefreshResult.RequestFailed) {
            val failureLabel = when (pollResult.reason) {
                GlucoseRefreshFailureReason.NETWORK_TIMEOUT -> "Sync timed out"
                GlucoseRefreshFailureReason.NETWORK_ERROR -> "Network unavailable"
                GlucoseRefreshFailureReason.AUTHENTICATION_FAILED,
                GlucoseRefreshFailureReason.SESSION_EXPIRED,
                -> "Dexcom sign-in required"
                GlucoseRefreshFailureReason.SERVER_ERROR,
                GlucoseRefreshFailureReason.PARSE_ERROR,
                GlucoseRefreshFailureReason.UNKNOWN,
                -> "Share sync error"
            }
            return when {
                reading != null -> "Updated ${formatClockTime(reading.timestamp)} • $failureLabel"
                lastSuccessfulPollMillis != null -> "Last poll ${formatClockTime(lastSuccessfulPollMillis)} • $failureLabel"
                else -> "$failureLabel • Retrying..."
            }
        }

        return when {
            reading != null -> "Updated ${formatClockTime(reading.timestamp)}"
            pollResult is GlucoseRefreshResult.NoNewData -> "Connected • No new readings"
            else -> "Waiting for glucose reading..."
        }
    }

    private fun formatReadingTitle(reading: GlucoseReading): String =
        if (reading.trend != Trend.None) {
            "${reading.value} mg/dL ${reading.trend.arrow}"
        } else {
            "${reading.value} mg/dL"
        }

    private fun formatClockTime(epochMillis: Long): String =
        TIME_FORMATTER.format(Instant.ofEpochMilli(epochMillis).atZone(zoneId))

    private companion object {
        const val MILLIS_PER_MINUTE = 60_000L
        val TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("h:mm a")
    }
}
