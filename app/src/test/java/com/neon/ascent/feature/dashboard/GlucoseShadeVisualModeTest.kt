package com.neon.ascent.feature.dashboard

import com.neon.ascent.core.common.NeonRed
import com.neon.ascent.core.common.NeonThemeData
import com.neon.ascent.core.common.NeonYellow
import com.neon.ascent.core.domain.alarm.AlarmRule
import com.neon.ascent.core.domain.glucose.GlucoseReading
import com.neon.ascent.core.domain.glucose.GlucoseSubject
import com.neon.ascent.core.domain.glucose.Trend
import com.neon.ascent.core.domain.notifications.brief.BriefCopyValidator
import com.neon.ascent.core.domain.notifications.brief.GlucoseClauseResolver
import com.neon.ascent.core.domain.notifications.brief.GlucoseSubjectSnapshot
import com.neon.ascent.core.domain.notifications.models.GlucoseClauseTrigger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GlucoseShadeVisualModeTest {

    @Test
    fun `glucoseClauseColor uses existing theme tokens across CYBER, STEVE, and PILOT`() {
        val cyber = NeonThemeData.cyber()
        val steve = NeonThemeData.steve()
        val pilot = NeonThemeData.pilot()

        // STEVE stays strictly within monochrome light theme tokens
        assertEquals(steve.accentDanger, glucoseClauseColor(GlucoseClauseTrigger.URGENT_LOW, steve))
        assertEquals(steve.accentDanger, glucoseClauseColor(GlucoseClauseTrigger.LOW, steve))
        assertEquals(steve.accentDanger, glucoseClauseColor(GlucoseClauseTrigger.HIGH, steve))
        assertEquals(steve.ink, glucoseClauseColor(GlucoseClauseTrigger.RAPID_FALL, steve))
        assertEquals(steve.ink, glucoseClauseColor(GlucoseClauseTrigger.RAPID_RISE, steve))
        assertEquals(steve.inkMuted, glucoseClauseColor(GlucoseClauseTrigger.NO_DATA, steve))

        // PILOT stays strictly within red night-vision cockpit theme tokens
        assertEquals(pilot.ink, glucoseClauseColor(GlucoseClauseTrigger.URGENT_LOW, pilot))
        assertEquals(pilot.ink, glucoseClauseColor(GlucoseClauseTrigger.LOW, pilot))
        assertEquals(pilot.ink, glucoseClauseColor(GlucoseClauseTrigger.HIGH, pilot))
        assertEquals(pilot.accent, glucoseClauseColor(GlucoseClauseTrigger.RAPID_FALL, pilot))
        assertEquals(pilot.accent, glucoseClauseColor(GlucoseClauseTrigger.RAPID_RISE, pilot))
        assertEquals(pilot.inkMuted, glucoseClauseColor(GlucoseClauseTrigger.NO_DATA, pilot))

        // CYBER uses existing neon palette and readable slate for NO_DATA
        assertEquals(NeonRed, glucoseClauseColor(GlucoseClauseTrigger.URGENT_LOW, cyber))
        assertEquals(NeonYellow, glucoseClauseColor(GlucoseClauseTrigger.RAPID_FALL, cyber))
        assertEquals(CyberBriefNoDataInk, glucoseClauseColor(GlucoseClauseTrigger.NO_DATA, cyber))

        // Guaranteed WCAG AA (>= 4.5:1) contrast on NeuralBriefCard background in every mode
        listOf(cyber, steve, pilot).forEach { theme ->
            val cardBg = if (theme.mode == com.neon.ascent.core.common.VisualMode.STEVE) {
                theme.surface
            } else {
                val a = theme.overlay.alpha
                androidx.compose.ui.graphics.Color(
                    red = theme.overlay.red * a + theme.canvas.red * (1f - a),
                    green = theme.overlay.green * a + theme.canvas.green * (1f - a),
                    blue = theme.overlay.blue * a + theme.canvas.blue * (1f - a),
                    alpha = 1f,
                )
            }
            GlucoseClauseTrigger.entries.forEach { trigger ->
                val color = glucoseClauseColor(trigger, theme)
                assertNotEquals("Trigger $trigger must not blend into canvas in ${theme.mode}", theme.canvas, color)
                assertNotEquals("Trigger $trigger must not blend into surface in ${theme.mode}", theme.surface, color)
                val ratio = wcagContrastRatio(color, cardBg)
                assertTrue(
                    "Expected >= 4.5:1 contrast for $trigger in ${theme.mode}, got $ratio",
                    ratio >= 4.5,
                )
            }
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
    fun `all glucose clauses stay facts-first with zero ERROR language`() {
        val now = 1_750_000_000_000L
        val minMs = 60_000L
        val rule = AlarmRule()
        val subjects = listOf(GlucoseSubject.self(), GlucoseSubject.other("Son"))

        val cases = listOf(
            // Urgent low, low, high, rapid fall, rapid rise, stale no-data, missing no-data
            Triple(52, Trend.DoubleDown, 2L),
            Triple(62, Trend.Down, 2L),
            Triple(215, Trend.Up, 2L),
            Triple(112, Trend.DoubleDown, 2L),
            Triple(140, Trend.DoubleUp, 2L),
            Triple(110, Trend.Flat, 25L),
            Triple(null, Trend.None, 0L),
        )

        subjects.forEach { subject ->
            cases.forEach { (value, trend, ageMinutes) ->
                val reading = value?.let {
                    GlucoseReading(
                        value = it,
                        timestamp = now - ageMinutes * minMs,
                        trend = trend,
                        subjectId = subject.id,
                    )
                }
                val clause = GlucoseClauseResolver.resolve(
                    snapshots = listOf(
                        GlucoseSubjectSnapshot(
                            subject = subject,
                            latestReading = reading,
                            isFollowerExpected = true,
                        )
                    ),
                    rule = rule,
                    nowMillis = now,
                )
                assertNotNull(clause)
                val texts = listOf(clause!!.cardClauseText, clause.shadeClauseText)
                texts.forEach { text ->
                    assertTrue("Expected valid brief copy: $text", BriefCopyValidator.isValid(text))
                    assertFalse("Must not contain ERROR: $text", text.contains("ERROR", ignoreCase = true))
                    assertFalse("Must not contain FAIL: $text", text.contains("FAIL", ignoreCase = true))
                }
            }
        }
    }
}
