package com.neon.ascent.follower

import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FollowerSurvivalTest {

    private class FakeAlarmSchedulerBackend(
        var nowElapsed: Long = 10_000L,
        var exactPermissionGranted: Boolean = true,
        var throwSecurityExceptionOnExact: Boolean = false,
    ) : AlarmSchedulerBackend {
        private var active: Boolean = false
        private var intervalMs: Long = ExactAlarmScheduler.DEFAULT_INTERVAL_MILLIS

        val exactTriggers = mutableListOf<Long>()
        val inexactTriggers = mutableListOf<Long>()
        var cancelCount: Int = 0

        override fun isActive(): Boolean = active

        override fun setActive(active: Boolean, intervalMillis: Long) {
            this.active = active
            this.intervalMs = intervalMillis
        }

        override fun getIntervalMillis(): Long = intervalMs

        override fun canScheduleExactAlarms(): Boolean = exactPermissionGranted

        override fun elapsedRealtime(): Long = nowElapsed

        override fun scheduleExactAndAllowWhileIdle(triggerAtElapsedMillis: Long) {
            if (throwSecurityExceptionOnExact) {
                throw SecurityException("Exact alarm denied")
            }
            exactTriggers += triggerAtElapsedMillis
        }

        override fun scheduleInexactAndAllowWhileIdle(triggerAtElapsedMillis: Long) {
            inexactTriggers += triggerAtElapsedMillis
        }

        override fun cancelPendingAlarm() {
            cancelCount++
        }

        override fun createExactAlarmSettingsIntent(): Intent = Intent()
    }

    private class FakeBatteryOptimizationBackend(
        var exempt: Boolean = false,
        var promptAvailable: Boolean = true,
    ) : BatteryOptimizationBackend {
        var lastPromptedAt: Long = 0L
        var promptLaunchCount: Int = 0

        override fun isIgnoringBatteryOptimizations(): Boolean = exempt

        override fun getLastPromptedAtMillis(): Long = lastPromptedAt

        override fun setLastPromptedAtMillis(timestampMillis: Long) {
            lastPromptedAt = timestampMillis
        }

        override fun launchOptimizationPrompt(launchContext: Context?): Boolean {
            if (!promptAvailable) return false
            promptLaunchCount++
            return true
        }

        override fun createRequestIgnoreIntent(): Intent = Intent()

        override fun createBatterySettingsFallbackIntent(): Intent = Intent()
    }

    @Test
    fun exactAlarmScheduler_usesSetExactAndAllowWhileIdleAndReschedulesOnPollTick() {
        val backend = FakeAlarmSchedulerBackend(nowElapsed = 100_000L, exactPermissionGranted = true)
        val scheduler = ExactAlarmScheduler(backend = backend)

        // Start schedules exact alarm at elapsed + 90s
        val scheduledExact = scheduler.start()
        assertTrue(scheduledExact)
        assertTrue(scheduler.isScheduled())
        assertEquals(listOf(190_000L), backend.exactTriggers)
        assertTrue(backend.inexactTriggers.isEmpty())

        // Poll tick advances time, reschedules itself BEFORE waking service
        backend.nowElapsed = 190_000L
        val events = mutableListOf<String>()
        FollowerPollReceiver.handlePollBroadcast(
            action = ExactAlarmScheduler.ACTION_POLL_TICK,
            scheduler = scheduler,
            onWakeService = {
                // Verify reschedule already happened prior to waking service
                assertEquals(2, backend.exactTriggers.size)
                events += "wake"
            },
        )
        assertEquals(listOf(190_000L, 280_000L), backend.exactTriggers)
        assertEquals(listOf("wake"), events)

        // ensureScheduled re-arms when active, and stop cancels & suppresses future ticks
        backend.nowElapsed = 300_000L
        assertTrue(scheduler.ensureScheduled())
        assertEquals(listOf(190_000L, 280_000L, 390_000L), backend.exactTriggers)

        scheduler.stop()
        assertFalse(scheduler.isScheduled())
        assertEquals(1, backend.cancelCount)
        assertFalse(scheduler.ensureScheduled())

        var wokeAfterStop = false
        FollowerPollReceiver.handlePollBroadcast(
            action = ExactAlarmScheduler.ACTION_POLL_TICK,
            scheduler = scheduler,
            onWakeService = { wokeAfterStop = true },
        )
        assertFalse(wokeAfterStop)
    }

    @Test
    fun exactAlarmScheduler_fallsBackToInexactAndUpgradesWhenPermissionGranted() {
        val backend = FakeAlarmSchedulerBackend(nowElapsed = 50_000L, exactPermissionGranted = false)
        val scheduler = ExactAlarmScheduler(backend = backend)

        assertFalse(scheduler.start(intervalMillis = 10_000L)) // clamped to MIN_INTERVAL_MILLIS (60s)
        assertEquals(listOf(110_000L), backend.inexactTriggers)
        assertTrue(backend.exactTriggers.isEmpty())

        // User grants SCHEDULE_EXACT_ALARM -> permission broadcast upgrades schedule to exact
        backend.exactPermissionGranted = true
        backend.nowElapsed = 120_000L
        FollowerPollReceiver.handlePollBroadcast(
            action = AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED,
            scheduler = scheduler,
            onWakeService = {},
        )
        assertEquals(listOf(180_000L), backend.exactTriggers)
    }

    @Test
    fun exactAlarmScheduler_handlesSecurityExceptionWithInexactFallback() {
        val backend = FakeAlarmSchedulerBackend(
            nowElapsed = 10_000L,
            exactPermissionGranted = true,
            throwSecurityExceptionOnExact = true,
        )
        val scheduler = ExactAlarmScheduler(backend = backend)

        assertFalse(scheduler.start())
        assertEquals(listOf(100_000L), backend.inexactTriggers)
    }

    @Test
    fun bootReceiver_restartsServiceAndSchedulerOnlyWhenEnabledAndSupportedAction() {
        var restarted = 0
        var skipped = 0

        assertTrue(
            FollowerBootReceiver.handleBootDecision(
                action = Intent.ACTION_BOOT_COMPLETED,
                shouldRun = true,
                onRestart = { restarted++ },
                onSkip = { skipped++ },
            ),
        )
        assertTrue(
            FollowerBootReceiver.handleBootDecision(
                action = FollowerBootReceiver.ACTION_QUICKBOOT_POWERON,
                shouldRun = true,
                onRestart = { restarted++ },
                onSkip = { skipped++ },
            ),
        )
        assertTrue(
            FollowerBootReceiver.handleBootDecision(
                action = Intent.ACTION_MY_PACKAGE_REPLACED,
                shouldRun = true,
                onRestart = { restarted++ },
                onSkip = { skipped++ },
            ),
        )
        assertEquals(3, restarted)
        assertEquals(0, skipped)

        // Disabled in DataStore -> skips restart and triggers cleanup
        assertFalse(
            FollowerBootReceiver.handleBootDecision(
                action = Intent.ACTION_BOOT_COMPLETED,
                shouldRun = false,
                onRestart = { restarted++ },
                onSkip = { skipped++ },
            ),
        )
        assertEquals(3, restarted)
        assertEquals(1, skipped)

        // Unsupported action -> ignored completely
        assertFalse(
            FollowerBootReceiver.handleBootDecision(
                action = "com.example.UNRELATED",
                shouldRun = true,
                onRestart = { restarted++ },
                onSkip = { skipped++ },
            ),
        )
        assertEquals(3, restarted)
        assertEquals(1, skipped)
    }

    @Test
    fun batteryOptimizationHelper_rechecksAndRepromptsAfterCooldownIfStillRestricted() {
        var now = 1_700_000_000_000L
        val backend = FakeBatteryOptimizationBackend(exempt = false, promptAvailable = true)
        val helper = BatteryOptimizationHelper(backend = backend, nowMillis = { now })

        // First recheck prompts immediately
        assertEquals(
            BatteryOptimizationRecheckResult.PROMPT_LAUNCHED,
            helper.recheckAndPromptIfNeeded(),
        )
        assertEquals(1, backend.promptLaunchCount)

        // Recheck within 24h cooldown does not nag
        now += 2L * 60L * 60L * 1000L
        assertEquals(
            BatteryOptimizationRecheckResult.COOLDOWN_ACTIVE,
            helper.recheckAndPromptIfNeeded(),
        )
        assertEquals(1, backend.promptLaunchCount)

        // After cooldown elapses and still restricted -> prompts again
        now += BatteryOptimizationHelper.DEFAULT_REPROMPT_INTERVAL_MILLIS
        assertEquals(
            BatteryOptimizationRecheckResult.PROMPT_LAUNCHED,
            helper.recheckAndPromptIfNeeded(),
        )
        assertEquals(2, backend.promptLaunchCount)

        // Once user grants exemption -> ALREADY_EXEMPT with no further prompts
        backend.exempt = true
        now += BatteryOptimizationHelper.DEFAULT_REPROMPT_INTERVAL_MILLIS
        assertEquals(
            BatteryOptimizationRecheckResult.ALREADY_EXEMPT,
            helper.recheckAndPromptIfNeeded(),
        )
        assertEquals(2, backend.promptLaunchCount)
    }

    @Test
    fun batteryOptimizationHelper_returnsUnavailableWhenNoSettingsActivityHandlesIntent() {
        val backend = FakeBatteryOptimizationBackend(exempt = false, promptAvailable = false)
        val helper = BatteryOptimizationHelper(backend = backend, nowMillis = { 1_000_000L })

        assertEquals(
            BatteryOptimizationRecheckResult.PROMPT_UNAVAILABLE,
            helper.recheckAndPromptIfNeeded(),
        )
        assertEquals(0L, backend.lastPromptedAt)
    }
}
