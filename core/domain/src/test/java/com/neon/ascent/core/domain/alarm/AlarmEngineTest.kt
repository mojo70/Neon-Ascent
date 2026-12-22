package com.neon.ascent.core.domain.alarm

import com.neon.ascent.core.domain.glucose.GlucoseReading
import com.neon.ascent.core.domain.glucose.GlucoseRefreshResult
import com.neon.ascent.core.domain.glucose.GlucoseRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmEngineTest {

    private val engine = AlarmEngine()
    private val defaultRule = AlarmRule()

    @Test
    fun `disabled rule always returns Idle without notifying`() {
        val disabledRule = AlarmRule(enabled = false)
        val urgentLow = reading(value = 45, timestamp = BASE_NOW)
        val activeState = AlarmState.Active(reason = AlarmReason.URGENT_LOW, since = BASE_NOW - 5 * MINUTE_MS)
        val snoozedState = AlarmState.Snoozed(until = BASE_NOW + 10 * MINUTE_MS, previousReason = AlarmReason.LOW)

        val fromIdle = engine.evaluate(
            latest = null,
            rule = disabledRule,
            currentState = AlarmState.Idle,
            now = BASE_NOW,
        )
        val fromActive = engine.evaluate(
            latest = urgentLow,
            rule = disabledRule,
            currentState = activeState,
            now = BASE_NOW,
        )
        val fromSnoozed = engine.evaluate(
            latest = urgentLow,
            rule = disabledRule,
            currentState = snoozedState,
            now = BASE_NOW,
        )

        listOf(fromIdle, fromActive, fromSnoozed).forEach { decision ->
            assertEquals(AlarmState.Idle, decision.state)
            assertFalse(decision.shouldNotify)
            assertEquals(NotificationPriority.NORMAL, decision.notificationPriority)
        }
    }

    @Test
    fun `null latest reading triggers NO_DATA and notifies`() {
        val decision = engine.evaluate(
            latest = null,
            rule = defaultRule,
            currentState = AlarmState.Idle,
            now = BASE_NOW,
        )

        assertEquals(AlarmState.Active(reason = AlarmReason.NO_DATA, since = BASE_NOW), decision.state)
        assertTrue(decision.shouldNotify)
        assertEquals(NotificationPriority.NORMAL, decision.notificationPriority)
        assertTrue(decision.message.isNotBlank())
    }

    @Test
    fun `reading older than timeout triggers NO_DATA and notifies`() {
        val staleTimestamp = BASE_NOW - (20 * MINUTE_MS + 1L)
        val staleReading = reading(value = 110, timestamp = staleTimestamp)

        val decision = engine.evaluate(
            latest = staleReading,
            rule = defaultRule,
            currentState = AlarmState.Idle,
            now = BASE_NOW,
        )

        assertEquals(AlarmState.Active(reason = AlarmReason.NO_DATA, since = BASE_NOW), decision.state)
        assertTrue(decision.shouldNotify)
        assertEquals(NotificationPriority.NORMAL, decision.notificationPriority)
    }

    @Test
    fun `reading exactly at timeout boundary does not trigger NO_DATA`() {
        val boundaryTimestamp = BASE_NOW - (20 * MINUTE_MS)
        val inRangeReading = reading(value = 110, timestamp = boundaryTimestamp)

        val decision = engine.evaluate(
            latest = inRangeReading,
            rule = defaultRule,
            currentState = AlarmState.Idle,
            now = BASE_NOW,
        )

        assertEquals(AlarmState.Idle, decision.state)
        assertFalse(decision.shouldNotify)
    }

    @Test
    fun `no data check takes precedence over stale urgent low reading`() {
        val staleUrgentLow = reading(value = 40, timestamp = BASE_NOW - 25 * MINUTE_MS)

        val decision = engine.evaluate(
            latest = staleUrgentLow,
            rule = defaultRule,
            currentState = AlarmState.Idle,
            now = BASE_NOW,
        )

        assertEquals(AlarmState.Active(reason = AlarmReason.NO_DATA, since = BASE_NOW), decision.state)
        assertTrue(decision.shouldNotify)
    }

    @Test
    fun `urgent low threshold triggers URGENT_LOW with MAX priority`() {
        val atThreshold = engine.evaluate(
            latest = reading(value = 55, timestamp = BASE_NOW),
            rule = defaultRule,
            currentState = AlarmState.Idle,
            now = BASE_NOW,
        )
        val belowThreshold = engine.evaluate(
            latest = reading(value = 48, timestamp = BASE_NOW),
            rule = defaultRule,
            currentState = AlarmState.Idle,
            now = BASE_NOW,
        )

        listOf(atThreshold, belowThreshold).forEach { decision ->
            assertEquals(AlarmState.Active(reason = AlarmReason.URGENT_LOW, since = BASE_NOW), decision.state)
            assertTrue(decision.shouldNotify)
            assertEquals(NotificationPriority.MAX, decision.notificationPriority)
        }
    }

    @Test
    fun `low threshold triggers LOW with HIGH priority`() {
        val justAboveUrgent = engine.evaluate(
            latest = reading(value = 56, timestamp = BASE_NOW),
            rule = defaultRule,
            currentState = AlarmState.Idle,
            now = BASE_NOW,
        )
        val atLowThreshold = engine.evaluate(
            latest = reading(value = 70, timestamp = BASE_NOW),
            rule = defaultRule,
            currentState = AlarmState.Idle,
            now = BASE_NOW,
        )

        listOf(justAboveUrgent, atLowThreshold).forEach { decision ->
            assertEquals(AlarmState.Active(reason = AlarmReason.LOW, since = BASE_NOW), decision.state)
            assertTrue(decision.shouldNotify)
            assertEquals(NotificationPriority.HIGH, decision.notificationPriority)
        }
    }

    @Test
    fun `high threshold triggers HIGH with HIGH priority`() {
        val atHighThreshold = engine.evaluate(
            latest = reading(value = 180, timestamp = BASE_NOW),
            rule = defaultRule,
            currentState = AlarmState.Idle,
            now = BASE_NOW,
        )
        val aboveHighThreshold = engine.evaluate(
            latest = reading(value = 240, timestamp = BASE_NOW),
            rule = defaultRule,
            currentState = AlarmState.Idle,
            now = BASE_NOW,
        )

        listOf(atHighThreshold, aboveHighThreshold).forEach { decision ->
            assertEquals(AlarmState.Active(reason = AlarmReason.HIGH, since = BASE_NOW), decision.state)
            assertTrue(decision.shouldNotify)
            assertEquals(NotificationPriority.HIGH, decision.notificationPriority)
        }
    }

    @Test
    fun `in range readings stay Idle without notifying`() {
        listOf(71, 110, 179).forEach { value ->
            val decision = engine.evaluate(
                latest = reading(value = value, timestamp = BASE_NOW),
                rule = defaultRule,
                currentState = AlarmState.Idle,
                now = BASE_NOW,
            )

            assertEquals(AlarmState.Idle, decision.state)
            assertFalse(decision.shouldNotify)
        }
    }

    @Test
    fun `debounce suppresses repeat notification for same Active reason and preserves since`() {
        val originalSince = BASE_NOW - 5 * MINUTE_MS
        val currentState = AlarmState.Active(reason = AlarmReason.HIGH, since = originalSince)

        val decision = engine.evaluate(
            latest = reading(value = 195, timestamp = BASE_NOW),
            rule = defaultRule,
            currentState = currentState,
            now = BASE_NOW,
        )

        assertEquals(AlarmState.Active(reason = AlarmReason.HIGH, since = originalSince), decision.state)
        assertFalse(decision.shouldNotify)
        assertEquals(NotificationPriority.HIGH, decision.notificationPriority)
    }

    @Test
    fun `snoozed alarm suppresses notification before expiry for same reason`() {
        val snoozeUntil = BASE_NOW + 15 * MINUTE_MS
        val snoozedState = AlarmState.Snoozed(until = snoozeUntil, previousReason = AlarmReason.HIGH)

        val decision = engine.evaluate(
            latest = reading(value = 200, timestamp = BASE_NOW),
            rule = defaultRule,
            currentState = snoozedState,
            now = BASE_NOW + 10 * MINUTE_MS,
        )

        assertEquals(snoozedState, decision.state)
        assertFalse(decision.shouldNotify)
    }

    @Test
    fun `snooze expiry re-triggers Active state and notification when condition persists`() {
        val snoozeUntil = BASE_NOW + 15 * MINUTE_MS
        val snoozedState = AlarmState.Snoozed(until = snoozeUntil, previousReason = AlarmReason.LOW)

        val atExpiry = engine.evaluate(
            latest = reading(value = 65, timestamp = snoozeUntil),
            rule = defaultRule,
            currentState = snoozedState,
            now = snoozeUntil,
        )
        val afterExpiry = engine.evaluate(
            latest = reading(value = 65, timestamp = snoozeUntil + MINUTE_MS),
            rule = defaultRule,
            currentState = snoozedState,
            now = snoozeUntil + MINUTE_MS,
        )

        assertEquals(AlarmState.Active(reason = AlarmReason.LOW, since = snoozeUntil), atExpiry.state)
        assertTrue(atExpiry.shouldNotify)

        assertEquals(
            AlarmState.Active(reason = AlarmReason.LOW, since = snoozeUntil + MINUTE_MS),
            afterExpiry.state,
        )
        assertTrue(afterExpiry.shouldNotify)
    }

    @Test
    fun `different reason breaks active snooze and notifies immediately`() {
        val snoozedState = AlarmState.Snoozed(
            until = BASE_NOW + 15 * MINUTE_MS,
            previousReason = AlarmReason.LOW,
        )

        val decision = engine.evaluate(
            latest = reading(value = 50, timestamp = BASE_NOW),
            rule = defaultRule,
            currentState = snoozedState,
            now = BASE_NOW + 5 * MINUTE_MS,
        )

        assertEquals(
            AlarmState.Active(reason = AlarmReason.URGENT_LOW, since = BASE_NOW + 5 * MINUTE_MS),
            decision.state,
        )
        assertTrue(decision.shouldNotify)
        assertEquals(NotificationPriority.MAX, decision.notificationPriority)
    }

    @Test
    fun `condition clearing transitions Active and Snoozed back to Idle without notifying`() {
        val normalReading = reading(value = 105, timestamp = BASE_NOW)
        val activeState = AlarmState.Active(reason = AlarmReason.HIGH, since = BASE_NOW - 10 * MINUTE_MS)
        val snoozedState = AlarmState.Snoozed(until = BASE_NOW + 10 * MINUTE_MS, previousReason = AlarmReason.LOW)

        val fromActive = engine.evaluate(
            latest = normalReading,
            rule = defaultRule,
            currentState = activeState,
            now = BASE_NOW,
        )
        val fromSnoozed = engine.evaluate(
            latest = normalReading,
            rule = defaultRule,
            currentState = snoozedState,
            now = BASE_NOW,
        )

        assertEquals(AlarmState.Idle, fromActive.state)
        assertFalse(fromActive.shouldNotify)

        assertEquals(AlarmState.Idle, fromSnoozed.state)
        assertFalse(fromSnoozed.shouldNotify)
    }

    @Test
    fun `transition from one Active reason to another notifies and updates since`() {
        val previousSince = BASE_NOW - 10 * MINUTE_MS
        val lowState = AlarmState.Active(reason = AlarmReason.LOW, since = previousSince)

        val lowToHigh = engine.evaluate(
            latest = reading(value = 190, timestamp = BASE_NOW),
            rule = defaultRule,
            currentState = lowState,
            now = BASE_NOW,
        )
        val lowToUrgentLow = engine.evaluate(
            latest = reading(value = 50, timestamp = BASE_NOW),
            rule = defaultRule,
            currentState = lowState,
            now = BASE_NOW,
        )

        assertEquals(AlarmState.Active(reason = AlarmReason.HIGH, since = BASE_NOW), lowToHigh.state)
        assertTrue(lowToHigh.shouldNotify)
        assertEquals(NotificationPriority.HIGH, lowToHigh.notificationPriority)

        assertEquals(AlarmState.Active(reason = AlarmReason.URGENT_LOW, since = BASE_NOW), lowToUrgentLow.state)
        assertTrue(lowToUrgentLow.shouldNotify)
        assertEquals(NotificationPriority.MAX, lowToUrgentLow.notificationPriority)
    }

    @Test
    fun `evaluateCurrentAlarm fetches latest reading from repository and evaluates it`() = runBlocking {
        val repoWithLow = FakeGlucoseRepository(latest = reading(value = 64, timestamp = BASE_NOW))
        val emptyRepo = FakeGlucoseRepository(latest = null)

        val lowDecision = repoWithLow.evaluateCurrentAlarm(
            rule = defaultRule,
            currentState = AlarmState.Idle,
            engine = engine,
            now = BASE_NOW,
        )
        val noDataDecision = emptyRepo.evaluateCurrentAlarm(
            rule = defaultRule,
            currentState = AlarmState.Idle,
            engine = engine,
            now = BASE_NOW,
        )

        assertEquals(AlarmState.Active(reason = AlarmReason.LOW, since = BASE_NOW), lowDecision.state)
        assertTrue(lowDecision.shouldNotify)
        assertEquals(NotificationPriority.HIGH, lowDecision.notificationPriority)

        assertEquals(AlarmState.Active(reason = AlarmReason.NO_DATA, since = BASE_NOW), noDataDecision.state)
        assertTrue(noDataDecision.shouldNotify)
        assertEquals(NotificationPriority.NORMAL, noDataDecision.notificationPriority)
    }

    private fun reading(value: Int, timestamp: Long): GlucoseReading = GlucoseReading(
        value = value,
        timestamp = timestamp,
    )

    private class FakeGlucoseRepository(
        private val latest: GlucoseReading?,
    ) : GlucoseRepository {
        override val lastSuccessfulPoll: StateFlow<Long?> = MutableStateFlow(null)
        override fun observeLatest(): Flow<GlucoseReading?> = flowOf(latest)
        override suspend fun refresh(): GlucoseRefreshResult = GlucoseRefreshResult.NoNewData(BASE_NOW)
        override suspend fun getHistory(hours: Int): List<GlucoseReading> = emptyList()
    }

    private companion object {
        const val MINUTE_MS = 60_000L
        const val BASE_NOW = 1_700_000_000_000L
    }
}
