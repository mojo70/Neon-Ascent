package com.neon.ascent.feature.glucose.ui.components

import com.neon.ascent.core.domain.alarm.AlarmDecision
import com.neon.ascent.core.domain.alarm.AlarmReason
import com.neon.ascent.core.domain.alarm.AlarmRule
import com.neon.ascent.core.domain.alarm.AlarmState
import com.neon.ascent.core.domain.alarm.NotificationPriority
import com.neon.ascent.core.domain.glucose.GlucoseReading
import com.neon.ascent.core.domain.glucose.NightscoutFallbackFailureReason
import com.neon.ascent.core.domain.glucose.NightscoutFallbackStatus
import com.neon.ascent.core.domain.glucose.Trend
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

class GlucoseUiFormattingTest {

    private val defaultRule = AlarmRule(
        highThreshold = 180,
        lowThreshold = 70,
        urgentLowThreshold = 55,
        noDataTimeoutMinutes = 20,
    )

    @Test
    fun classifyGlucoseZone_mapsInRangeNearThresholdAndOutOfRange() {
        assertEquals(GlucoseZone.OUT_OF_RANGE, classifyGlucoseZone(54, defaultRule))
        assertEquals(GlucoseZone.OUT_OF_RANGE, classifyGlucoseZone(70, defaultRule))
        assertEquals(GlucoseZone.NEAR_THRESHOLD, classifyGlucoseZone(71, defaultRule))
        assertEquals(GlucoseZone.NEAR_THRESHOLD, classifyGlucoseZone(85, defaultRule))
        assertEquals(GlucoseZone.IN_RANGE, classifyGlucoseZone(86, defaultRule))
        assertEquals(GlucoseZone.IN_RANGE, classifyGlucoseZone(120, defaultRule))
        assertEquals(GlucoseZone.IN_RANGE, classifyGlucoseZone(164, defaultRule))
        assertEquals(GlucoseZone.NEAR_THRESHOLD, classifyGlucoseZone(165, defaultRule))
        assertEquals(GlucoseZone.NEAR_THRESHOLD, classifyGlucoseZone(179, defaultRule))
        assertEquals(GlucoseZone.OUT_OF_RANGE, classifyGlucoseZone(180, defaultRule))
        assertEquals(GlucoseZone.OUT_OF_RANGE, classifyGlucoseZone(230, defaultRule))
    }

    @Test
    fun formatReadingAge_handlesSecondsMinutesHoursAndDays() {
        val now = 1_700_000_000_000L
        assertEquals("Just now", formatReadingAge(now - 30_000L, now))
        assertEquals("1 min ago", formatReadingAge(now - 60_000L, now))
        assertEquals("2 min ago", formatReadingAge(now - 2 * 60_000L, now))
        assertEquals("1h ago", formatReadingAge(now - 60 * 60_000L, now))
        assertEquals("1h 15m ago", formatReadingAge(now - 75 * 60_000L, now))
        assertEquals("2d ago", formatReadingAge(now - 48 * 60 * 60_000L, now))
    }

    @Test
    fun isReadingStale_respectsNoDataTimeoutMinutes() {
        val now = 1_700_000_000_000L
        val fresh = GlucoseReading(value = 110, timestamp = now - 10 * 60_000L)
        val stale = GlucoseReading(value = 110, timestamp = now - 21 * 60_000L)

        assertFalse(isReadingStale(fresh, defaultRule, now))
        assertTrue(isReadingStale(stale, defaultRule, now))
    }

    @Test
    fun prepareGraphReadings_filtersWindowAndSortsChronologically() {
        val now = 1_700_000_000_000L
        val newest = GlucoseReading(value = 112, timestamp = now - 5 * 60_000L)
        val middle = GlucoseReading(value = 128, timestamp = now - 2 * 60 * 60_000L)
        val tooOld = GlucoseReading(value = 140, timestamp = now - 8 * 60 * 60_000L)

        val (visible, _) = prepareGraphReadings(
            history = listOf(newest, tooOld, middle),
            windowHours = 6,
            nowMillis = now,
        )

        assertEquals(listOf(middle, newest), visible)
    }

    @Test
    fun computeGraphYBounds_enclosesThresholdsAndOutlierReadings() {
        val highOutlier = GlucoseReading(value = 315, timestamp = 1_000L)
        val (minY, maxY) = computeGraphYBounds(listOf(highOutlier), defaultRule)

        assertTrue(minY <= 40)
        assertTrue(maxY >= 330)
    }

    @Test
    fun trendAccessibilityDescription_coversAllTrends() {
        assertEquals("Steady", trendAccessibilityDescription(Trend.Flat))
        assertEquals("Rising slightly", trendAccessibilityDescription(Trend.FortyFiveUp))
        assertEquals("Rising", trendAccessibilityDescription(Trend.Up))
        assertEquals("Rising rapidly", trendAccessibilityDescription(Trend.DoubleUp))
        assertEquals("Falling slightly", trendAccessibilityDescription(Trend.FortyFiveDown))
        assertEquals("Falling", trendAccessibilityDescription(Trend.Down))
        assertEquals("Falling rapidly", trendAccessibilityDescription(Trend.DoubleDown))
        assertEquals("Unknown trend", trendAccessibilityDescription(Trend.None))
    }

    @Test
    fun formatLastUpdatedTimestamp_formatsClockTimeAndNullState() {
        assertEquals("Last updated: Never", formatLastUpdatedTimestamp(null, ZoneOffset.UTC))
        // 1970-01-01T14:05:00Z -> 2:05 PM UTC
        val millis = (14 * 60 + 5) * 60_000L
        assertEquals("Last updated 2:05 PM", formatLastUpdatedTimestamp(millis, ZoneOffset.UTC))
    }

    @Test
    fun formatLastSuccessfulPoll_distinguishesHealthyAndUnreachableStates() {
        val now = 1_700_000_000_000L

        assertEquals(
            "Updated just now",
            formatLastSuccessfulPoll(
                lastSuccessfulPollMillis = now - 20_000L,
                fallbackUpdatedMillis = null,
                nowMillis = now,
                isShareUnreachable = false,
            ),
        )
        assertEquals(
            "Updated 2 min ago",
            formatLastSuccessfulPoll(
                lastSuccessfulPollMillis = now - 2 * 60_000L,
                fallbackUpdatedMillis = null,
                nowMillis = now,
                isShareUnreachable = false,
            ),
        )
        assertEquals(
            "Updated 5 min ago",
            formatLastSuccessfulPoll(
                lastSuccessfulPollMillis = null,
                fallbackUpdatedMillis = now - 5 * 60_000L,
                nowMillis = now,
                isShareUnreachable = false,
            ),
        )
        assertEquals(
            "Not synced yet",
            formatLastSuccessfulPoll(
                lastSuccessfulPollMillis = null,
                fallbackUpdatedMillis = null,
                nowMillis = now,
                isShareUnreachable = false,
            ),
        )
        assertEquals(
            "Last success 18 min ago",
            formatLastSuccessfulPoll(
                lastSuccessfulPollMillis = now - 18 * 60_000L,
                fallbackUpdatedMillis = now - 10 * 60_000L,
                nowMillis = now,
                isShareUnreachable = true,
            ),
        )
        assertEquals(
            "Last success just now",
            formatLastSuccessfulPoll(
                lastSuccessfulPollMillis = now - 10_000L,
                fallbackUpdatedMillis = null,
                nowMillis = now,
                isShareUnreachable = true,
            ),
        )
        assertEquals(
            "No successful poll yet",
            formatLastSuccessfulPoll(
                lastSuccessfulPollMillis = null,
                fallbackUpdatedMillis = now - 5 * 60_000L,
                nowMillis = now,
                isShareUnreachable = true,
            ),
        )
    }

    @Test
    fun formatDebugPollTimestamp_formatsNullAndExactClockWithAge() {
        val baseMillis = (14 * 60 + 5) * 60_000L + 9_000L // 1970-01-01T14:05:09Z -> 2:05:09 PM UTC
        assertEquals("Never", formatDebugPollTimestamp(null, baseMillis, ZoneOffset.UTC))
        assertEquals(
            "2:05:09 PM (Just now)",
            formatDebugPollTimestamp(baseMillis, baseMillis + 15_000L, ZoneOffset.UTC),
        )
        assertEquals(
            "2:05:09 PM (3 min ago)",
            formatDebugPollTimestamp(baseMillis, baseMillis + 3 * 60_000L, ZoneOffset.UTC),
        )
    }

    @Test
    fun formatAlarmDecisionDebugSummary_formatsNullIdleActiveAndSnoozed() {
        val ts = (14 * 60 + 5) * 60_000L + 9_000L // 2:05:09 PM UTC

        assertEquals(
            "NONE (not evaluated)",
            formatAlarmDecisionDebugSummary(null, ZoneOffset.UTC),
        )
        assertEquals(
            "IDLE · notify=false · prio=NORMAL",
            formatAlarmDecisionDebugSummary(
                AlarmDecision(
                    state = AlarmState.Idle,
                    shouldNotify = false,
                    message = "",
                    notificationPriority = NotificationPriority.NORMAL,
                ),
                ZoneOffset.UTC,
            ),
        )
        assertEquals(
            "ACTIVE(URGENT_LOW since 2:05:09 PM) · notify=true · prio=MAX",
            formatAlarmDecisionDebugSummary(
                AlarmDecision(
                    state = AlarmState.Active(reason = AlarmReason.URGENT_LOW, since = ts),
                    shouldNotify = true,
                    message = "Urgent low: 52 mg/dL",
                    notificationPriority = NotificationPriority.MAX,
                ),
                ZoneOffset.UTC,
            ),
        )
        assertEquals(
            "SNOOZED(HIGH until 2:05:09 PM) · notify=false · prio=NORMAL",
            formatAlarmDecisionDebugSummary(
                AlarmDecision(
                    state = AlarmState.Snoozed(until = ts, previousReason = AlarmReason.HIGH),
                    shouldNotify = false,
                    message = "Snoozed",
                    notificationPriority = NotificationPriority.NORMAL,
                ),
                ZoneOffset.UTC,
            ),
        )
    }

    @Test
    fun formatNightscoutFallbackDebugTag_coversIdleSucceededAndFailed() {
        assertNull(formatNightscoutFallbackDebugTag(NightscoutFallbackStatus.Idle))
        assertEquals(
            "NS ok (12)",
            formatNightscoutFallbackDebugTag(
                NightscoutFallbackStatus.Succeeded(readingCount = 12, atMillis = 1_000L),
            ),
        )
        assertEquals(
            "NS err (UNAUTHORIZED 401)",
            formatNightscoutFallbackDebugTag(
                NightscoutFallbackStatus.Failed(
                    reason = NightscoutFallbackFailureReason.UNAUTHORIZED,
                    httpCode = 401,
                    atMillis = 1_000L,
                ),
            ),
        )
    }
}
