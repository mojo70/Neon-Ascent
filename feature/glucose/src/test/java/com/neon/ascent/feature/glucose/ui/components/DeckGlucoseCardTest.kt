package com.neon.ascent.feature.glucose.ui.components

import com.neon.ascent.core.common.NeonThemeData
import com.neon.ascent.core.domain.alarm.AlarmRule
import com.neon.ascent.core.domain.glucose.GlucoseDataSource
import com.neon.ascent.core.domain.glucose.GlucoseReading
import com.neon.ascent.core.domain.glucose.Trend
import com.neon.ascent.feature.glucose.ui.GlucoseReliabilityStatus
import com.neon.ascent.feature.glucose.ui.GlucoseUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeckGlucoseCardTest {

    private val now = 1_700_000_000_000L
    private val defaultRule = AlarmRule(
        highThreshold = 180,
        lowThreshold = 70,
        urgentLowThreshold = 55,
        noDataTimeoutMinutes = 20,
    )

    @Test
    fun resolveDeckGlucosePresentation_liveInRangeReadingShowsValueArrowAgeAndGreenZone() {
        val state = GlucoseUiState(
            latest = GlucoseReading(
                value = 114,
                timestamp = now - 2 * 60_000L,
                trend = Trend.Flat,
            ),
            isFollowing = true,
            rule = defaultRule,
            isLoading = false,
        )

        val result = resolveDeckGlucosePresentation(state, now)

        assertEquals("114", result.valueText)
        assertEquals("→", result.trendArrow)
        assertNull(result.emptyHeadline)
        assertEquals("IN RANGE", result.badgeLabel)
        assertEquals("2 min ago", result.secondaryText)
        assertEquals(GlucoseZone.IN_RANGE, result.valueZone)
        assertEquals(GlucoseZone.IN_RANGE, result.badgeZone)
        assertFalse(result.isWarningSecondary)
        assertFalse(result.isMutedReading)
    }

    @Test
    fun resolveDeckGlucosePresentation_nearThresholdShowsYellowZone() {
        val state = GlucoseUiState(
            latest = GlucoseReading(
                value = 172,
                timestamp = now - 15_000L,
                trend = Trend.FortyFiveUp,
            ),
            isFollowing = true,
            rule = defaultRule,
            isLoading = false,
        )

        val result = resolveDeckGlucosePresentation(state, now)

        assertEquals("172", result.valueText)
        assertEquals("↗", result.trendArrow)
        assertEquals("NEAR LIMIT", result.badgeLabel)
        assertEquals("Just now", result.secondaryText)
        assertEquals(GlucoseZone.NEAR_THRESHOLD, result.valueZone)
        assertEquals(GlucoseZone.NEAR_THRESHOLD, result.badgeZone)
    }

    @Test
    fun resolveDeckGlucosePresentation_urgentLowShowsRedZoneAndUrgentBadge() {
        val state = GlucoseUiState(
            latest = GlucoseReading(
                value = 52,
                timestamp = now - 60_000L,
                trend = Trend.DoubleDown,
            ),
            isFollowing = true,
            rule = defaultRule,
            isLoading = false,
        )

        val result = resolveDeckGlucosePresentation(state, now)

        assertEquals("52", result.valueText)
        assertEquals("⇊", result.trendArrow)
        assertEquals("URGENT LOW", result.badgeLabel)
        assertEquals("1 min ago", result.secondaryText)
        assertEquals(GlucoseZone.OUT_OF_RANGE, result.valueZone)
        assertEquals(GlucoseZone.OUT_OF_RANGE, result.badgeZone)
    }

    @Test
    fun resolveDeckGlucosePresentation_notFollowingWithNoReadingShowsClearNotFollowingState() {
        val noCredsState = GlucoseUiState(
            latest = null,
            isFollowing = false,
            hasCredentials = false,
            isLoading = false,
        )
        val hasCredsState = noCredsState.copy(hasCredentials = true)

        val noCredsResult = resolveDeckGlucosePresentation(noCredsState, now)
        val hasCredsResult = resolveDeckGlucosePresentation(hasCredsState, now)

        assertNull(noCredsResult.valueText)
        assertEquals("Not following", noCredsResult.emptyHeadline)
        assertEquals("OFF", noCredsResult.badgeLabel)
        assertEquals("Tap to connect", noCredsResult.secondaryText)
        assertEquals(GlucoseZone.NO_DATA, noCredsResult.valueZone)

        assertEquals("Not following", hasCredsResult.emptyHeadline)
        assertEquals("Tap to start", hasCredsResult.secondaryText)
    }

    @Test
    fun resolveDeckGlucosePresentation_notFollowingWithCachedReadingMarksNotFollowing() {
        val state = GlucoseUiState(
            latest = GlucoseReading(
                value = 110,
                timestamp = now - 10 * 60_000L,
                trend = Trend.Flat,
            ),
            isFollowing = false,
            rule = defaultRule,
            isLoading = false,
        )

        val result = resolveDeckGlucosePresentation(state, now)

        assertEquals("110", result.valueText)
        assertEquals("NOT FOLLOWING", result.badgeLabel)
        assertEquals("10 min ago", result.secondaryText)
        assertTrue(result.isMutedReading)
        assertEquals(GlucoseZone.NO_DATA, result.badgeZone)
    }

    @Test
    fun resolveDeckGlucosePresentation_followingWithNoReadingShowsNoDataStates() {
        val sensorMissing = resolveDeckGlucosePresentation(
            GlucoseUiState(
                latest = null,
                isFollowing = true,
                reliabilityStatus = GlucoseReliabilityStatus.NO_SENSOR_DATA,
                isLoading = false,
            ),
            now,
        )
        assertNull(sensorMissing.valueText)
        assertEquals("No data", sensorMissing.emptyHeadline)
        assertEquals("NO DATA", sensorMissing.badgeLabel)
        assertEquals("Waiting for sensor", sensorMissing.secondaryText)

        val shareOffline = resolveDeckGlucosePresentation(
            GlucoseUiState(
                latest = null,
                isFollowing = true,
                reliabilityStatus = GlucoseReliabilityStatus.SHARE_UNREACHABLE,
                isLoading = false,
            ),
            now,
        )
        assertEquals("No data", shareOffline.emptyHeadline)
        assertEquals("SHARE OFFLINE", shareOffline.badgeLabel)
        assertEquals("Cannot reach Share", shareOffline.secondaryText)
        assertTrue(shareOffline.isWarningSecondary)
    }

    @Test
    fun resolveDeckGlucosePresentation_staleReadingWhileFollowingFlagsNoDataWarning() {
        val state = GlucoseUiState(
            latest = GlucoseReading(
                value = 118,
                timestamp = now - 25 * 60_000L,
                trend = Trend.Flat,
            ),
            isFollowing = true,
            rule = defaultRule,
            reliabilityStatus = GlucoseReliabilityStatus.NO_SENSOR_DATA,
            isLoading = false,
        )

        val result = resolveDeckGlucosePresentation(state, now)

        assertEquals("118", result.valueText)
        assertEquals("NO DATA", result.badgeLabel)
        assertEquals("25 min ago · Stale", result.secondaryText)
        assertTrue(result.isWarningSecondary)
        assertEquals(GlucoseZone.NEAR_THRESHOLD, result.badgeZone)
    }

    @Test
    fun glucoseZoneColor_adaptsAcrossCyberSteveAndPilotModes() {
        val cyber = NeonThemeData.cyber()
        val steve = NeonThemeData.steve()
        val pilot = NeonThemeData.pilot()

        // All three modes distinguish green / yellow / red zones
        listOf(cyber, steve, pilot).forEach { theme ->
            val green = glucoseZoneColor(GlucoseZone.IN_RANGE, theme)
            val yellow = glucoseZoneColor(GlucoseZone.NEAR_THRESHOLD, theme)
            val red = glucoseZoneColor(GlucoseZone.OUT_OF_RANGE, theme)
            assertNotEquals(green, yellow)
            assertNotEquals(yellow, red)
            assertNotEquals(green, red)
        }

        // PILOT and STEVE do not reuse raw CYBER neon green
        assertNotEquals(
            glucoseZoneColor(GlucoseZone.IN_RANGE, cyber),
            glucoseZoneColor(GlucoseZone.IN_RANGE, steve),
        )
        assertNotEquals(
            glucoseZoneColor(GlucoseZone.IN_RANGE, cyber),
            glucoseZoneColor(GlucoseZone.IN_RANGE, pilot),
        )
    }

    @Test
    fun resolveDeckGlucosePresentation_showsSubtleViaNightscoutIndicatorOnlyForFallbackReadings() {
        val nsState = GlucoseUiState(
            latest = GlucoseReading(
                value = 122,
                timestamp = now - 3 * 60_000L,
                trend = Trend.Flat,
                source = GlucoseDataSource.NIGHTSCOUT,
            ),
            isFollowing = true,
            rule = defaultRule,
            isLoading = false,
        )

        val nsResult = resolveDeckGlucosePresentation(nsState, now)
        assertEquals("3 min ago · via Nightscout", nsResult.secondaryText)
        assertTrue(nsResult.accessibilitySummary.contains("via Nightscout"))

        val shareState = nsState.copy(
            latest = nsState.latest!!.copy(source = GlucoseDataSource.SHARE),
        )
        val shareResult = resolveDeckGlucosePresentation(shareState, now)
        assertEquals("3 min ago", shareResult.secondaryText)
        assertFalse(shareResult.accessibilitySummary.contains("Nightscout"))
    }
}
