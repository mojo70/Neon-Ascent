package com.neon.ascent.follower

import com.neon.ascent.core.domain.alarm.AlarmReason
import com.neon.ascent.core.domain.alarm.AlarmRule
import com.neon.ascent.core.domain.alarm.AlarmState
import com.neon.ascent.core.domain.glucose.GlucoseAccount
import com.neon.ascent.core.domain.glucose.GlucoseReading
import com.neon.ascent.core.domain.glucose.GlucoseRefreshFailureReason
import com.neon.ascent.core.domain.glucose.GlucoseRefreshResult
import com.neon.ascent.core.domain.glucose.Trend
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

class MultiAccountFollowerCoordinatorTest {

    @Test
    fun `evaluates each account independently with its own AlarmRule thresholds`() {
        val coordinator = MultiAccountFollowerCoordinator(zoneId = ZoneOffset.UTC)
        val t0 = 1_700_000_000_000L

        val selfAcct = GlucoseAccount.self(
            id = "acct_self",
            thresholds = AlarmRule(highThreshold = 180, lowThreshold = 70, urgentLowThreshold = 55),
        )
        val mayaAcct = GlucoseAccount.other(
            displayName = "Maya",
            id = "acct_maya",
            thresholds = AlarmRule(highThreshold = 220, lowThreshold = 80, urgentLowThreshold = 60),
        )

        // Identical 195 mg/dL reading: HIGH for SELF (threshold 180), normal/Idle for Maya (threshold 220)
        val plan = coordinator.evaluateAll(
            inputs = listOf(
                AccountEvaluationInput(
                    account = selfAcct,
                    reading = GlucoseReading(value = 195, timestamp = t0, trend = Trend.Up, subjectId = selfAcct.subjectId),
                    lastSuccessfulPollMillis = t0,
                    pollResult = null,
                ),
                AccountEvaluationInput(
                    account = mayaAcct,
                    reading = GlucoseReading(value = 195, timestamp = t0, trend = Trend.Flat, subjectId = mayaAcct.subjectId),
                    lastSuccessfulPollMillis = t0,
                    pollResult = null,
                ),
            ),
            now = t0 + 10_000L,
        )

        val selfAction = plan.alarmActions.first { it.accountId == selfAcct.id }
        val mayaAction = plan.alarmActions.first { it.accountId == mayaAcct.id }

        assertTrue(selfAction.action is AlarmNotificationAction.Post)
        val selfSpec = (selfAction.action as AlarmNotificationAction.Post).spec
        assertEquals(AlarmReason.HIGH, selfSpec.snoozeReason)
        assertEquals(FollowerService.ALARM_NOTIFICATION_ID, selfSpec.notificationId)
        assertFalse(selfSpec.title.contains("Maya"))

        assertEquals(AlarmNotificationAction.Cancel, mayaAction.action)
        assertTrue(coordinator.alarmStateFor(selfAcct.id) is AlarmState.Active)
        assertEquals(AlarmState.Idle, coordinator.alarmStateFor(mayaAcct.id))
    }

    @Test
    fun `simultaneous alarms across accounts use distinct notification IDs and isolated snooze`() {
        val coordinator = MultiAccountFollowerCoordinator(zoneId = ZoneOffset.UTC)
        val t0 = 1_700_000_000_000L

        val selfAcct = GlucoseAccount.self(
            id = "acct_self",
            thresholds = AlarmRule(highThreshold = 180, lowThreshold = 70, urgentLowThreshold = 55),
        )
        val mayaAcct = GlucoseAccount.other(
            displayName = "Maya",
            id = "acct_maya",
            thresholds = AlarmRule(highThreshold = 200, lowThreshold = 80, urgentLowThreshold = 60),
        )

        val inputs = listOf(
            AccountEvaluationInput(
                account = selfAcct,
                reading = GlucoseReading(value = 210, timestamp = t0, trend = Trend.Up, subjectId = selfAcct.subjectId),
                lastSuccessfulPollMillis = t0,
                pollResult = null,
            ),
            AccountEvaluationInput(
                account = mayaAcct,
                reading = GlucoseReading(value = 55, timestamp = t0, trend = Trend.DoubleDown, subjectId = mayaAcct.subjectId),
                lastSuccessfulPollMillis = t0,
                pollResult = null,
            ),
        )

        val plan = coordinator.evaluateAll(inputs = inputs, now = t0 + 5_000L)
        val selfPost = (plan.alarmActions.first { it.accountId == selfAcct.id }.action as AlarmNotificationAction.Post).spec
        val mayaPost = (plan.alarmActions.first { it.accountId == mayaAcct.id }.action as AlarmNotificationAction.Post).spec

        // Distinct notification IDs and subject-scoped titles
        assertNotEquals(selfPost.notificationId, mayaPost.notificationId)
        assertEquals(FollowerService.ALARM_NOTIFICATION_ID, selfPost.notificationId)
        assertTrue(mayaPost.notificationId >= FollowerService.OTHER_ALARM_NOTIFICATION_ID_BASE)
        assertEquals(AlarmReason.HIGH, selfPost.snoozeReason)
        assertEquals(AlarmReason.URGENT_LOW, mayaPost.snoozeReason)
        assertTrue(mayaPost.title.contains("Maya"))
        assertTrue(mayaPost.useFullScreenIntent)
        assertFalse(selfPost.useFullScreenIntent)

        // Ongoing status notification tracks primary (SELF) without mixing Maya's reading
        assertEquals(FollowerService.STATUS_NOTIFICATION_ID, plan.statusUpdate.notificationId)
        assertTrue(plan.statusUpdate.title.startsWith("210 mg/dL"))
        assertFalse(plan.statusUpdate.title.contains("Maya"))

        // Snoozing ONLY Maya cancels Maya's notification and keeps SELF active
        val snoozePlan = coordinator.snooze(
            accountId = mayaAcct.id,
            reasonOverride = AlarmReason.URGENT_LOW,
            snoozeMinutes = 15,
            now = t0 + 60_000L,
            isTestAlarm = false,
            inputs = inputs,
        )

        assertEquals(1, snoozePlan.alarmActions.size)
        assertEquals(mayaAcct.id, snoozePlan.alarmActions.single().accountId)
        assertEquals(mayaPost.notificationId, snoozePlan.alarmActions.single().notificationId)
        assertEquals(AlarmNotificationAction.Cancel, snoozePlan.alarmActions.single().action)

        assertTrue(coordinator.alarmStateFor(mayaAcct.id) is AlarmState.Snoozed)
        assertTrue(coordinator.alarmStateFor(selfAcct.id) is AlarmState.Active)
    }

    @Test
    fun `staleness and NO_DATA failure on one account does not affect another healthy account`() {
        val coordinator = MultiAccountFollowerCoordinator(zoneId = ZoneOffset.UTC)
        val now = 1_700_000_000_000L

        val selfAcct = GlucoseAccount.self(
            id = "acct_self",
            thresholds = AlarmRule(noDataTimeoutMinutes = 20),
        )
        val alexAcct = GlucoseAccount.other(
            displayName = "Alex",
            id = "acct_alex",
            thresholds = AlarmRule(noDataTimeoutMinutes = 20),
        )

        val plan = coordinator.evaluateAll(
            inputs = listOf(
                AccountEvaluationInput(
                    account = selfAcct,
                    reading = GlucoseReading(value = 110, timestamp = now - 30 * 60_000L, trend = Trend.Flat, subjectId = selfAcct.subjectId),
                    lastSuccessfulPollMillis = now - 30 * 60_000L,
                    pollResult = GlucoseRefreshResult.RequestFailed(
                        reason = GlucoseRefreshFailureReason.NETWORK_TIMEOUT,
                        message = "Timeout",
                    ),
                ),
                AccountEvaluationInput(
                    account = alexAcct,
                    reading = GlucoseReading(value = 104, timestamp = now - 60_000L, trend = Trend.Flat, subjectId = alexAcct.subjectId),
                    lastSuccessfulPollMillis = now - 60_000L,
                    pollResult = null,
                ),
            ),
            now = now,
        )

        val selfAlarm = plan.alarmActions.first { it.accountId == selfAcct.id }.action as AlarmNotificationAction.Post
        assertEquals(AlarmReason.NO_DATA, selfAlarm.spec.snoozeReason)
        assertEquals(AlarmState.Idle, coordinator.alarmStateFor(alexAcct.id))
        assertEquals(
            AlarmNotificationAction.Cancel,
            plan.alarmActions.first { it.accountId == alexAcct.id }.action,
        )
    }

    @Test
    fun `disabling an account cancels its stale alarm notification without disturbing others`() {
        val coordinator = MultiAccountFollowerCoordinator(zoneId = ZoneOffset.UTC)
        val t0 = 1_700_000_000_000L

        val selfAcct = GlucoseAccount.self(id = "acct_self")
        val mayaAcct = GlucoseAccount.other(displayName = "Maya", id = "acct_maya")

        val initialPlan = coordinator.evaluateAll(
            inputs = listOf(
                AccountEvaluationInput(
                    account = selfAcct,
                    reading = GlucoseReading(value = 115, timestamp = t0, trend = Trend.Flat, subjectId = selfAcct.subjectId),
                    lastSuccessfulPollMillis = t0,
                    pollResult = null,
                ),
                AccountEvaluationInput(
                    account = mayaAcct,
                    reading = GlucoseReading(value = 60, timestamp = t0, trend = Trend.Down, subjectId = mayaAcct.subjectId),
                    lastSuccessfulPollMillis = t0,
                    pollResult = null,
                ),
            ),
            now = t0 + 5_000L,
        )
        val mayaNotificationId = coordinator.notificationIdFor(mayaAcct.id)!!
        assertTrue(initialPlan.alarmActions.first { it.accountId == mayaAcct.id }.action is AlarmNotificationAction.Post)

        // Disable Maya
        val updatedPlan = coordinator.evaluateAll(
            inputs = listOf(
                AccountEvaluationInput(
                    account = selfAcct,
                    reading = GlucoseReading(value = 116, timestamp = t0 + 60_000L, trend = Trend.Flat, subjectId = selfAcct.subjectId),
                    lastSuccessfulPollMillis = t0 + 60_000L,
                    pollResult = null,
                ),
                AccountEvaluationInput(
                    account = mayaAcct.copy(enabled = false),
                    reading = GlucoseReading(value = 60, timestamp = t0, trend = Trend.Down, subjectId = mayaAcct.subjectId),
                    lastSuccessfulPollMillis = t0,
                    pollResult = null,
                ),
            ),
            now = t0 + 65_000L,
        )

        assertTrue(mayaNotificationId in updatedPlan.cancelledNotificationIds)
        assertNull(coordinator.alarmStateFor(mayaAcct.id))
        assertEquals(AlarmState.Idle, coordinator.alarmStateFor(selfAcct.id))
    }

    @Test
    fun `restoreSnoozedStates keeps snoozed subject suppressed across restart without affecting other subjects`() {
        val coordinator = MultiAccountFollowerCoordinator(zoneId = ZoneOffset.UTC)
        val t0 = 1_700_000_000_000L

        val selfAcct = GlucoseAccount.self(id = "acct_self")
        val mayaAcct = GlucoseAccount.other(displayName = "Maya", id = "acct_maya")

        coordinator.restoreSnoozedStates(
            accounts = listOf(selfAcct, mayaAcct),
            snoozedBySubjectId = mapOf(
                mayaAcct.subjectId to AlarmState.Snoozed(
                    until = t0 + 15 * 60_000L,
                    previousReason = AlarmReason.LOW,
                ),
            ),
            now = t0,
        )

        val plan = coordinator.evaluateAll(
            inputs = listOf(
                AccountEvaluationInput(
                    account = selfAcct,
                    reading = GlucoseReading(value = 65, timestamp = t0, trend = Trend.Down, subjectId = selfAcct.subjectId),
                    lastSuccessfulPollMillis = t0,
                    pollResult = null,
                ),
                AccountEvaluationInput(
                    account = mayaAcct,
                    reading = GlucoseReading(value = 65, timestamp = t0, trend = Trend.Down, subjectId = mayaAcct.subjectId),
                    lastSuccessfulPollMillis = t0,
                    pollResult = null,
                ),
            ),
            now = t0 + 60_000L,
        )

        // SELF was NOT snoozed -> fires LOW alarm
        assertTrue(plan.alarmActions.first { it.accountId == selfAcct.id }.action is AlarmNotificationAction.Post)
        assertTrue(coordinator.alarmStateFor(selfAcct.id) is AlarmState.Active)

        // Maya WAS snoozed before restart -> remains snoozed and suppressed
        assertEquals(
            AlarmNotificationAction.Cancel,
            plan.alarmActions.first { it.accountId == mayaAcct.id }.action,
        )
        assertTrue(coordinator.alarmStateFor(mayaAcct.id) is AlarmState.Snoozed)
    }

    @Test
    fun `dismissing test alarm cancels only TEST_ALARM_NOTIFICATION_ID and preserves live SELF alarm`() {
        val coordinator = MultiAccountFollowerCoordinator(zoneId = ZoneOffset.UTC)
        val t0 = 1_700_000_000_000L
        val selfAcct = GlucoseAccount.self(id = "acct_self")
        val inputs = listOf(
            AccountEvaluationInput(
                account = selfAcct,
                reading = GlucoseReading(value = 64, timestamp = t0, trend = Trend.Down, subjectId = selfAcct.subjectId),
                lastSuccessfulPollMillis = t0,
                pollResult = null,
            ),
        )

        coordinator.evaluateAll(inputs = inputs, now = t0 + 5_000L)
        assertTrue(coordinator.alarmStateFor(selfAcct.id) is AlarmState.Active)

        val dismissTestPlan = coordinator.snooze(
            accountId = null,
            reasonOverride = AlarmReason.URGENT_LOW,
            snoozeMinutes = 15,
            now = t0 + 10_000L,
            isTestAlarm = true,
            inputs = inputs,
        )

        assertEquals(setOf(FollowerService.TEST_ALARM_NOTIFICATION_ID), dismissTestPlan.cancelledNotificationIds)
        assertFalse(FollowerService.ALARM_NOTIFICATION_ID in dismissTestPlan.cancelledNotificationIds)
        assertTrue(dismissTestPlan.alarmActions.isEmpty())
        assertTrue(coordinator.alarmStateFor(selfAcct.id) is AlarmState.Active)
    }
}
