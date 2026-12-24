package com.neon.ascent.feature.glucose.ui.components

import com.neon.ascent.core.common.NeonThemeData
import com.neon.ascent.core.domain.alarm.AlarmRule
import com.neon.ascent.core.domain.glucose.GlucoseAccount
import com.neon.ascent.core.domain.glucose.GlucoseDataSource
import com.neon.ascent.core.domain.glucose.GlucoseReading
import com.neon.ascent.core.domain.glucose.GlucoseSubject
import com.neon.ascent.core.domain.glucose.Trend
import com.neon.ascent.feature.glucose.ui.GlucoseAccountItemUi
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

        // PILOT stays strictly within red night-vision cockpit theme tokens
        // and keeps NO_DATA readable (inkMuted instead of low-contrast inkFaint)
        assertEquals(pilot.inkMuted, glucoseZoneColor(GlucoseZone.IN_RANGE, pilot))
        assertEquals(pilot.accent, glucoseZoneColor(GlucoseZone.NEAR_THRESHOLD, pilot))
        assertEquals(pilot.ink, glucoseZoneColor(GlucoseZone.OUT_OF_RANGE, pilot))
        assertEquals(pilot.inkMuted, glucoseZoneColor(GlucoseZone.NO_DATA, pilot))

        // Every mode keeps zone colors and muted ink >= 4.5:1 WCAG AA contrast on card surface
        listOf(cyber, steve, pilot).forEach { theme ->
            GlucoseZone.entries.forEach { zone ->
                val fg = glucoseZoneColor(zone, theme)
                val ratio = wcagContrastRatio(fg, theme.surface)
                assertTrue(
                    "Expected >= 4.5:1 contrast for $zone in ${theme.mode}, got $ratio",
                    ratio >= 4.5,
                )
            }
            val mutedRatio = wcagContrastRatio(glucoseMutedInk(theme), theme.surface)
            assertTrue(
                "Expected >= 4.5:1 contrast for muted ink in ${theme.mode}, got $mutedRatio",
                mutedRatio >= 4.5,
            )
            val selectedChipBg = androidx.compose.ui.graphics.Color(
                red = theme.accent.red * 0.16f + theme.surface.red * 0.84f,
                green = theme.accent.green * 0.16f + theme.surface.green * 0.84f,
                blue = theme.accent.blue * 0.16f + theme.surface.blue * 0.84f,
                alpha = 1f,
            )
            val selectedChipRatio = wcagContrastRatio(
                glucoseSelectedChipTextColor(theme),
                selectedChipBg,
            )
            assertTrue(
                "Expected >= 4.5:1 contrast for selected chip in ${theme.mode}, got $selectedChipRatio",
                selectedChipRatio >= 4.5,
            )
        }
    }

    private fun wcagContrastRatio(
        fg: androidx.compose.ui.graphics.Color,
        bg: androidx.compose.ui.graphics.Color,
    ): Double {
        fun channel(c: Float): Double =
            if (c <= 0.03928f) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
        fun luminance(color: androidx.compose.ui.graphics.Color): Double =
            0.2126 * channel(color.red) + 0.7152 * channel(color.green) + 0.0722 * channel(color.blue)
        val l1 = luminance(fg)
        val l2 = luminance(bg)
        return (maxOf(l1, l2) + 0.05) / (minOf(l1, l2) + 0.05)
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

    @Test
    fun resolveDeckGlucosePresentation_showsSubjectInLabelWhenMultipleSubjectsExistOrFollowingOther() {
        val self = GlucoseSubject.self()
        val son = GlucoseSubject.other("Son")

        // Single SELF subject -> plain "GLUCOSE"
        val singleSelf = resolveDeckGlucosePresentation(
            GlucoseUiState(
                latest = GlucoseReading(value = 110, timestamp = now - 60_000L, trend = Trend.Flat),
                isFollowing = true,
                rule = defaultRule,
                isLoading = false,
                activeSubject = self,
                knownSubjects = listOf(self),
            ),
            now,
        )
        assertEquals("GLUCOSE", singleSelf.sectionLabel)

        // Multiple subjects, SELF active -> "GLUCOSE · You"
        val multiSelf = resolveDeckGlucosePresentation(
            GlucoseUiState(
                latest = GlucoseReading(value = 110, timestamp = now - 60_000L, trend = Trend.Flat),
                isFollowing = true,
                rule = defaultRule,
                isLoading = false,
                activeSubject = self,
                knownSubjects = listOf(self, son),
            ),
            now,
        )
        assertEquals("GLUCOSE · You", multiSelf.sectionLabel)
        assertTrue(multiSelf.accessibilitySummary.contains("You"))

        // Multiple subjects, OTHER active -> "GLUCOSE · Son"
        val multiOther = resolveDeckGlucosePresentation(
            GlucoseUiState(
                latest = GlucoseReading(
                    value = 54,
                    timestamp = now - 60_000L,
                    trend = Trend.Down,
                    subjectId = son.id,
                ),
                isFollowing = true,
                rule = defaultRule,
                isLoading = false,
                activeSubject = son,
                knownSubjects = listOf(self, son),
            ),
            now,
        )
        assertEquals("GLUCOSE · Son", multiOther.sectionLabel)
        assertTrue(multiOther.accessibilitySummary.contains("Son"))
        assertFalse(multiOther.sectionLabel.contains("You"))

        // Single OTHER subject -> still clearly names that subject
        val singleOther = resolveDeckGlucosePresentation(
            GlucoseUiState(
                latest = GlucoseReading(
                    value = 120,
                    timestamp = now - 60_000L,
                    trend = Trend.Flat,
                    subjectId = son.id,
                ),
                isFollowing = true,
                rule = defaultRule,
                isLoading = false,
                activeSubject = son,
                knownSubjects = listOf(son),
            ),
            now,
        )
        assertEquals("GLUCOSE · Son", singleOther.sectionLabel)
    }

    @Test
    fun resolveDeckGlucosePresentation_alignsRapidTrendUrgencyWithShade() {
        val rapidFall = resolveDeckGlucosePresentation(
            GlucoseUiState(
                latest = GlucoseReading(
                    value = 112,
                    timestamp = now - 60_000L,
                    trend = Trend.DoubleDown,
                ),
                isFollowing = true,
                rule = defaultRule,
                isLoading = false,
            ),
            now,
        )
        assertEquals("FALLING FAST", rapidFall.badgeLabel)
        assertEquals(GlucoseZone.NEAR_THRESHOLD, rapidFall.valueZone)
        assertEquals(GlucoseZone.NEAR_THRESHOLD, rapidFall.badgeZone)

        val rapidRise = resolveDeckGlucosePresentation(
            GlucoseUiState(
                latest = GlucoseReading(
                    value = 140,
                    timestamp = now - 60_000L,
                    trend = Trend.DoubleUp,
                ),
                isFollowing = true,
                rule = defaultRule,
                isLoading = false,
            ),
            now,
        )
        assertEquals("RISING FAST", rapidRise.badgeLabel)
        assertEquals(GlucoseZone.NEAR_THRESHOLD, rapidRise.valueZone)
        assertEquals(GlucoseZone.NEAR_THRESHOLD, rapidRise.badgeZone)

        // Urgent low still takes precedence over rapid fall
        val urgentLowRapid = resolveDeckGlucosePresentation(
            GlucoseUiState(
                latest = GlucoseReading(
                    value = 52,
                    timestamp = now - 60_000L,
                    trend = Trend.DoubleDown,
                ),
                isFollowing = true,
                rule = defaultRule,
                isLoading = false,
            ),
            now,
        )
        assertEquals("URGENT LOW", urgentLowRapid.badgeLabel)
        assertEquals(GlucoseZone.OUT_OF_RANGE, urgentLowRapid.valueZone)
        assertEquals(GlucoseZone.OUT_OF_RANGE, urgentLowRapid.badgeZone)
    }

    @Test
    fun resolveDeckGlucosePresentation_withConfiguredAccountsAlwaysShowsYouOrDisplayNameAndSwitchableOrder() {
        val self = GlucoseAccount.self()
        val maya = GlucoseAccount.other(displayName = "Maya", id = "acct_maya")
        val alex = GlucoseAccount.other(displayName = "Alex", id = "acct_alex")

        // Single configured SELF account explicitly labels "GLUCOSE · You"
        val singleSelfAccount = GlucoseUiState(
            latest = GlucoseReading(value = 115, timestamp = now - 60_000L, trend = Trend.Flat),
            isFollowing = true,
            rule = defaultRule,
            isLoading = false,
            activeSubject = self.toGlucoseSubject(),
            knownSubjects = listOf(self.toGlucoseSubject()),
            accounts = listOf(GlucoseAccountItemUi(account = self, hasShareCredentials = true)),
        )
        assertEquals("GLUCOSE · You", resolveDeckGlucosePresentation(singleSelfAccount, now).sectionLabel)
        assertEquals(listOf(self.toGlucoseSubject()), resolveDeckSwitchableSubjects(singleSelfAccount))

        // Multiple accounts produce canonical SELF-first switchable subject list
        val multiAccountState = singleSelfAccount.copy(
            accounts = listOf(
                GlucoseAccountItemUi(account = maya, hasShareCredentials = true),
                GlucoseAccountItemUi(account = self, hasShareCredentials = true),
                GlucoseAccountItemUi(account = alex, hasShareCredentials = true),
            ),
        )
        assertEquals(
            listOf("You", "Alex", "Maya"),
            resolveDeckSwitchableSubjects(multiAccountState).map { it.resolvedDisplayName },
        )
    }
}
