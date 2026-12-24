package com.neon.ascent.follower

import com.neon.ascent.core.domain.alarm.AlarmReason
import com.neon.ascent.core.domain.alarm.AlarmRule
import com.neon.ascent.core.domain.alarm.AlarmState
import com.neon.ascent.core.domain.alarm.NotificationPriority
import com.neon.ascent.core.domain.glucose.GlucoseReading
import com.neon.ascent.core.domain.glucose.Trend
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

class FollowerNotificationCoordinatorTest {

    private val defaultRule = AlarmRule(
        highThreshold = 180,
        lowThreshold = 70,
        urgentLowThreshold = 55,
        noDataTimeoutMinutes = 20,
        enabled = true,
    )

    @Test
    fun statusNotification_alwaysUsesSameIdAndStatusChannel_acrossLifecycle() {
        val coordinator = FollowerNotificationCoordinator(zoneId = ZoneOffset.UTC)
        val t0 = 1_700_000_000_000L

        val initialSpec = coordinator.buildStatusSpec(reading = null, lastSuccessfulPollMillis = null)
        assertEquals(FollowerService.STATUS_NOTIFICATION_ID, initialSpec.notificationId)
        assertEquals(GlucoseNotificationChannels.CHANNEL_GLUCOSE_STATUS, initialSpec.channelId)

        val lowPlan = coordinator.evaluate(
            reading = GlucoseReading(value = 65, timestamp = t0, trend = Trend.Down),
            rule = defaultRule,
            now = t0 + 10_000L,
            lastSuccessfulPollMillis = t0 + 10_000L,
        )
        assertEquals(FollowerService.STATUS_NOTIFICATION_ID, lowPlan.statusUpdate.notificationId)
        assertEquals(GlucoseNotificationChannels.CHANNEL_GLUCOSE_STATUS, lowPlan.statusUpdate.channelId)
        assertTrue(lowPlan.alarmAction is AlarmNotificationAction.Post)

        // Same LOW reason debounces alarm but still updates status notification in place
        val debouncedPlan = coordinator.evaluate(
            reading = GlucoseReading(value = 64, timestamp = t0 + 60_000L, trend = Trend.Down),
            rule = defaultRule,
            now = t0 + 70_000L,
            lastSuccessfulPollMillis = t0 + 70_000L,
        )
        assertEquals(FollowerService.STATUS_NOTIFICATION_ID, debouncedPlan.statusUpdate.notificationId)
        assertEquals(AlarmNotificationAction.NoChange, debouncedPlan.alarmAction)
        assertTrue(debouncedPlan.statusUpdate.title.startsWith("64 mg/dL"))
    }

    @Test
    fun urgentLowAlarm_usesGlucoseAlarmChannelAndEnablesFullScreenIntent() {
        val coordinator = FollowerNotificationCoordinator(zoneId = ZoneOffset.UTC)
        val t0 = 1_700_000_000_000L

        val plan = coordinator.evaluate(
            reading = GlucoseReading(value = 50, timestamp = t0, trend = Trend.DoubleDown),
            rule = defaultRule,
            now = t0 + 5_000L,
            lastSuccessfulPollMillis = t0 + 5_000L,
        )

        val post = plan.alarmAction as? AlarmNotificationAction.Post
        assertTrue("Expected alarm Post action for URGENT_LOW", post != null)
        val spec = post!!.spec
        assertEquals(FollowerService.ALARM_NOTIFICATION_ID, spec.notificationId)
        assertEquals(GlucoseNotificationChannels.CHANNEL_GLUCOSE_ALARM, spec.channelId)
        assertEquals(NotificationPriority.MAX, spec.priority)
        assertTrue(spec.useFullScreenIntent)
        assertEquals(AlarmReason.URGENT_LOW, spec.snoozeReason)
        assertFalse(spec.isTestAlarm)
    }

    @Test
    fun lowAndHighAlarms_useStandardAlarmChannelWithoutFullScreenIntent() {
        val coordinator = FollowerNotificationCoordinator(zoneId = ZoneOffset.UTC)
        val t0 = 1_700_000_000_000L

        val highPlan = coordinator.evaluate(
            reading = GlucoseReading(value = 210, timestamp = t0, trend = Trend.Up),
            rule = defaultRule,
            now = t0 + 5_000L,
            lastSuccessfulPollMillis = t0 + 5_000L,
            subjectLabel = "Alex",
        )

        val post = highPlan.alarmAction as AlarmNotificationAction.Post
        assertEquals(FollowerService.ALARM_NOTIFICATION_ID, post.spec.notificationId)
        assertEquals(GlucoseNotificationChannels.CHANNEL_GLUCOSE_ALARM_STANDARD, post.spec.channelId)
        assertEquals(NotificationPriority.HIGH, post.spec.priority)
        assertFalse(post.spec.useFullScreenIntent)
        assertEquals(AlarmReason.HIGH, post.spec.snoozeReason)
        assertTrue(post.spec.title.contains("Alex"))
        assertTrue(highPlan.statusUpdate.title.contains("Alex"))
    }

    @Test
    fun customSoundChannels_routeUrgentLowAndStandardAlarmsIndependently() {
        val coordinator = FollowerNotificationCoordinator(zoneId = ZoneOffset.UTC)
        val urgentCustom = "glucose_alarm_u_deadbeef"
        val standardCustom = "glucose_alarm_s_cafebabe"

        val urgentSpec = coordinator.createTestAlarmSpec(
            reason = AlarmReason.URGENT_LOW,
            urgentLowChannelId = urgentCustom,
            standardAlarmChannelId = standardCustom,
        )
        val highSpec = coordinator.createTestAlarmSpec(
            reason = AlarmReason.HIGH,
            urgentLowChannelId = urgentCustom,
            standardAlarmChannelId = standardCustom,
        )

        assertEquals(urgentCustom, urgentSpec.channelId)
        assertTrue(urgentSpec.useFullScreenIntent)
        assertEquals(standardCustom, highSpec.channelId)
        assertFalse(highSpec.useFullScreenIntent)
    }

    @Test
    fun snoozeAction_updatesAlarmStateCancelsOnlyAlarmAndSuppressesReAlertsUntilExpiry() {
        val coordinator = FollowerNotificationCoordinator(zoneId = ZoneOffset.UTC)
        val t0 = 1_700_000_000_000L
        val lowReading = GlucoseReading(value = 65, timestamp = t0, trend = Trend.Flat)

        // 1. Activate LOW alarm
        val activePlan = coordinator.evaluate(
            reading = lowReading,
            rule = defaultRule,
            now = t0 + 5_000L,
            lastSuccessfulPollMillis = t0 + 5_000L,
        )
        assertTrue(activePlan.alarmAction is AlarmNotificationAction.Post)
        assertTrue(coordinator.currentState is AlarmState.Active)

        // 2. User taps Snooze on the alarm notification (15 minutes)
        val snoozeTime = t0 + 30_000L
        val snoozePlan = coordinator.snooze(
            reasonOverride = AlarmReason.LOW,
            snoozeMinutes = 15,
            now = snoozeTime,
            isTestAlarm = false,
            reading = lowReading,
            lastSuccessfulPollMillis = t0 + 5_000L,
        )
        val snoozedState = coordinator.currentState as? AlarmState.Snoozed
        assertTrue(snoozedState != null)
        assertEquals(AlarmReason.LOW, snoozedState!!.previousReason)
        assertEquals(snoozeTime + 15 * 60_000L, snoozedState.until)
        assertEquals(AlarmNotificationAction.Cancel, snoozePlan.alarmAction)
        assertEquals(FollowerService.STATUS_NOTIFICATION_ID, snoozePlan.statusUpdate.notificationId)
        assertTrue(snoozePlan.statusUpdate.contentText.startsWith("Alarm snoozed until "))

        // 3. Subsequent LOW readings during snooze window do NOT re-alert
        val suppressedPlan = coordinator.evaluate(
            reading = GlucoseReading(value = 63, timestamp = snoozeTime + 5 * 60_000L, trend = Trend.Flat),
            rule = defaultRule,
            now = snoozeTime + 5 * 60_000L,
            lastSuccessfulPollMillis = snoozeTime + 5 * 60_000L,
        )
        assertEquals(AlarmNotificationAction.Cancel, suppressedPlan.alarmAction)
        assertTrue(coordinator.currentState is AlarmState.Snoozed)

        // 4. Escalation to URGENT_LOW breaks snooze immediately and triggers full-screen alarm
        val escalatedPlan = coordinator.evaluate(
            reading = GlucoseReading(value = 52, timestamp = snoozeTime + 6 * 60_000L, trend = Trend.DoubleDown),
            rule = defaultRule,
            now = snoozeTime + 6 * 60_000L,
            lastSuccessfulPollMillis = snoozeTime + 6 * 60_000L,
        )
        val escalatedPost = escalatedPlan.alarmAction as AlarmNotificationAction.Post
        assertEquals(AlarmReason.URGENT_LOW, escalatedPost.spec.snoozeReason)
        assertTrue(escalatedPost.spec.useFullScreenIntent)

        // 5. Snooze again and verify re-alert fires once snooze expires
        val secondSnoozeTime = snoozeTime + 7 * 60_000L
        coordinator.snooze(
            reasonOverride = AlarmReason.URGENT_LOW,
            snoozeMinutes = 10,
            now = secondSnoozeTime,
            isTestAlarm = false,
            reading = GlucoseReading(value = 52, timestamp = secondSnoozeTime, trend = Trend.Flat),
            lastSuccessfulPollMillis = secondSnoozeTime,
        )
        val afterExpiryTime = secondSnoozeTime + 11 * 60_000L
        val reAlertPlan = coordinator.evaluate(
            reading = GlucoseReading(value = 53, timestamp = afterExpiryTime - 30_000L, trend = Trend.Flat),
            rule = defaultRule,
            now = afterExpiryTime,
            lastSuccessfulPollMillis = afterExpiryTime,
        )
        assertTrue(reAlertPlan.alarmAction is AlarmNotificationAction.Post)
        assertTrue(coordinator.currentState is AlarmState.Active)
    }

    @Test
    fun whenConditionClears_cancelsOnlyAlarmAndLeavesStatusNotificationUpdatedInPlace() {
        val coordinator = FollowerNotificationCoordinator(zoneId = ZoneOffset.UTC)
        val t0 = 1_700_000_000_000L

        val alarmPlan = coordinator.evaluate(
            reading = GlucoseReading(value = 220, timestamp = t0, trend = Trend.Up),
            rule = defaultRule,
            now = t0 + 10_000L,
            lastSuccessfulPollMillis = t0 + 10_000L,
        )
        assertTrue(alarmPlan.alarmAction is AlarmNotificationAction.Post)
        assertTrue(coordinator.currentState is AlarmState.Active)

        // Glucose returns to normal range
        val t1 = t0 + 5 * 60_000L
        val clearedPlan = coordinator.evaluate(
            reading = GlucoseReading(value = 118, timestamp = t1, trend = Trend.Flat),
            rule = defaultRule,
            now = t1 + 10_000L,
            lastSuccessfulPollMillis = t1 + 10_000L,
        )

        assertEquals(AlarmState.Idle, coordinator.currentState)
        assertEquals(AlarmNotificationAction.Cancel, clearedPlan.alarmAction)
        assertEquals(FollowerService.STATUS_NOTIFICATION_ID, clearedPlan.statusUpdate.notificationId)
        assertEquals(GlucoseNotificationChannels.CHANNEL_GLUCOSE_STATUS, clearedPlan.statusUpdate.channelId)
        assertTrue(clearedPlan.statusUpdate.title.contains("118 mg/dL"))
        assertTrue(clearedPlan.statusUpdate.contentText.startsWith("Updated "))
    }

    @Test
    fun testAlarm_forcesHighPriorityFullScreenNotificationWithoutLiveDataAndPreservesAlarmState() {
        val coordinator = FollowerNotificationCoordinator(zoneId = ZoneOffset.UTC)
        assertEquals(AlarmState.Idle, coordinator.currentState)

        val testSpec = coordinator.createTestAlarmSpec(AlarmReason.URGENT_LOW)

        assertEquals(FollowerService.TEST_ALARM_NOTIFICATION_ID, testSpec.notificationId)
        assertTrue(testSpec.notificationId != FollowerService.ALARM_NOTIFICATION_ID)
        assertTrue(testSpec.notificationId != FollowerService.STATUS_NOTIFICATION_ID)
        assertEquals(GlucoseNotificationChannels.CHANNEL_GLUCOSE_ALARM, testSpec.channelId)
        assertEquals(NotificationPriority.MAX, testSpec.priority)
        assertTrue(testSpec.useFullScreenIntent)
        assertTrue(testSpec.isTestAlarm)
        assertEquals(AlarmReason.URGENT_LOW, testSpec.snoozeReason)
        // Live alarm state must remain untouched
        assertEquals(AlarmState.Idle, coordinator.currentState)

        // Dismissing the test alarm cancels ONLY the test alarm without snoozing live state
        val dismissPlan = coordinator.snooze(
            reasonOverride = AlarmReason.URGENT_LOW,
            snoozeMinutes = 15,
            now = 1_700_000_000_000L,
            isTestAlarm = true,
            reading = null,
            lastSuccessfulPollMillis = null,
        )
        assertEquals(AlarmNotificationAction.Cancel, dismissPlan.alarmAction)
        assertEquals(AlarmState.Idle, coordinator.currentState)
    }

    @Test
    fun restoreSnoozedState_suppressesReAlertAfterProcessRestartUntilExpiryOrEscalation() {
        val coordinator = FollowerNotificationCoordinator(zoneId = ZoneOffset.UTC)
        val t0 = 1_700_000_000_000L
        val snoozedUntil = t0 + 15 * 60_000L

        coordinator.restoreSnoozedState(
            snoozed = AlarmState.Snoozed(until = snoozedUntil, previousReason = AlarmReason.LOW),
            now = t0,
        )
        assertTrue(coordinator.currentState is AlarmState.Snoozed)

        // Same LOW condition while snoozed -> remains suppressed (no duplicate alarm after restart)
        val suppressed = coordinator.evaluate(
            reading = GlucoseReading(value = 64, timestamp = t0 + 60_000L, trend = Trend.Flat),
            rule = defaultRule,
            now = t0 + 2 * 60_000L,
            lastSuccessfulPollMillis = t0 + 2 * 60_000L,
        )
        assertEquals(AlarmNotificationAction.Cancel, suppressed.alarmAction)
        assertTrue(coordinator.currentState is AlarmState.Snoozed)

        // Escalation to URGENT_LOW still breaks restored snooze immediately
        val escalated = coordinator.evaluate(
            reading = GlucoseReading(value = 50, timestamp = t0 + 3 * 60_000L, trend = Trend.DoubleDown),
            rule = defaultRule,
            now = t0 + 3 * 60_000L,
            lastSuccessfulPollMillis = t0 + 3 * 60_000L,
        )
        assertTrue(escalated.alarmAction is AlarmNotificationAction.Post)
        assertEquals(
            AlarmReason.URGENT_LOW,
            (escalated.alarmAction as AlarmNotificationAction.Post).spec.snoozeReason,
        )
    }
}
