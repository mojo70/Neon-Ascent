package com.neon.ascent.feature.codex.ui

import com.neon.ascent.core.domain.workout.models.ProgressionRate
import com.neon.ascent.core.domain.workout.models.StallSignal
import com.neon.ascent.core.domain.workout.models.StrengthCurveSeries
import org.junit.Assert.assertEquals
import org.junit.Test

class StrengthCurveFormattingTest {

    @Test
    fun `formatE1rm renders whole numbers cleanly and preserves decimals below 100`() {
        assertEquals("252", formatE1rm(252.4f))
        assertEquals("92.5", formatE1rm(92.5f))
        assertEquals("80", formatE1rm(80.02f))
    }

    @Test
    fun `formatShortTrendCopy prioritizes stall flag over progression rate`() {
        val stalled = StrengthCurveSeries(
            exerciseId = "squat",
            exerciseName = "Back Squat",
            points = emptyList(),
            latestE1rm = 315f,
            peakE1rm = 316f,
            progressionRate = ProgressionRate(1f, 0.3f, 1.2f, 24L, 4, hasEnoughData = true),
            stallSignal = StallSignal(
                isStalled = true,
                sessionsEvaluated = 4,
                bestRecentE1rm = 316f,
                baselineE1rm = 315f,
                deltaE1rm = 1f
            ),
            includesHeavyData = false,
            repCap = 12
        )

        assertEquals("STALLED · 4 SESS", formatShortTrendCopy(stalled, "lbs"))
    }

    @Test
    fun `formatShortTrendCopy formats positive negative steady and baseline states`() {
        val progressing = StrengthCurveSeries(
            exerciseId = "bench",
            exerciseName = "Bench Press",
            points = emptyList(),
            latestE1rm = 252f,
            peakE1rm = 252f,
            progressionRate = ProgressionRate(12f, 5f, 11.7f, 28L, 4, hasEnoughData = true),
            stallSignal = StallSignal(false, 4, 252f, 240f, 12f),
            includesHeavyData = false,
            repCap = 12
        )
        assertEquals("+11.7 lbs/4wk", formatShortTrendCopy(progressing, "lbs"))

        val declining = progressing.copy(
            progressionRate = ProgressionRate(-6f, -2.5f, -4.2f, 28L, 4, hasEnoughData = true)
        )
        assertEquals("-4.2 kg/4wk", formatShortTrendCopy(declining, "kg"))

        val steady = progressing.copy(
            progressionRate = ProgressionRate(0.2f, 0.1f, 0.2f, 28L, 3, hasEnoughData = true)
        )
        assertEquals("STEADY · 4WK", formatShortTrendCopy(steady, "lbs"))

        val insufficient = progressing.copy(
            progressionRate = ProgressionRate(0f, 0f, 0f, 0L, 1, hasEnoughData = false)
        )
        assertEquals("BUILDING BASELINE", formatShortTrendCopy(insufficient, "lbs"))
    }
}
