package com.neon.ascent.core.domain.workout.rules

import com.neon.ascent.core.domain.workout.importer.StrengthCurveSourceFilter
import com.neon.ascent.core.domain.workout.models.CompletedWorkingSet
import com.neon.ascent.core.domain.workout.models.Exercise
import com.neon.ascent.core.domain.workout.models.Implement
import com.neon.ascent.core.domain.workout.models.MovementType
import com.neon.ascent.core.domain.workout.models.SessionSource
import com.neon.ascent.core.domain.workout.models.SetType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class StrengthCurveCalculatorTest {

    private val utc = ZoneOffset.UTC

    private fun workingSet(
        sessionId: String,
        dateIso: String,
        exerciseId: String = "bench_press",
        weight: Float,
        reps: Int,
        source: SessionSource = SessionSource.NATIVE,
        isDeload: Boolean = false,
        setType: SetType = SetType.NORMAL
    ): CompletedWorkingSet {
        val instant = Instant.parse(dateIso)
        return CompletedWorkingSet(
            sessionId = sessionId,
            sessionDate = instant,
            sessionSource = source,
            isDeload = isDeload,
            workoutLogId = "log_${sessionId}_$exerciseId",
            exerciseId = exerciseId,
            weight = weight,
            reps = reps,
            setType = setType,
            setTimestamp = instant
        )
    }

    private fun exercise(
        id: String,
        name: String,
        familyId: String,
        implement: Implement = Implement.BARBELL,
        isPrimaryVariant: Boolean = false
    ) = Exercise(
        id = id,
        name = name,
        description = "",
        cues = emptyList(),
        muscleGroups = emptyList(),
        equipment = emptyList(),
        movementType = MovementType.COMPOUND_UPPER,
        familyId = familyId,
        familyName = name,
        implement = implement,
        isPrimaryVariant = isPrimaryVariant
    )

    @Test
    fun epleyFormula_returnsExactWeightForSingleAndScaledForMultipleReps() {
        assertEquals(315f, StrengthCurveCalculator.calculateEpleyE1rm(315f, 1), 0.001f)
        // 225 * (1 + 5 / 30.0) = 262.5
        assertEquals(262.5f, StrengthCurveCalculator.calculateEpleyE1rm(225f, 5), 0.01f)
        // 200 * (1 + 12 / 30.0) = 280.0
        assertEquals(280f, StrengthCurveCalculator.calculateEpleyE1rm(200f, 12), 0.01f)
        assertEquals(0f, StrengthCurveCalculator.calculateEpleyE1rm(0f, 5), 0.001f)
        assertEquals(0f, StrengthCurveCalculator.calculateEpleyE1rm(200f, 0), 0.001f)
    }

    @Test
    fun nativePreferredOverHeavy_sameCalendarDaySameExercise_usesNativeOnly() {
        val nativeSameDay = workingSet(
            sessionId = "native_1",
            dateIso = "2026-03-10T17:00:00Z",
            exerciseId = "bench_press",
            weight = 225f,
            reps = 5, // e1RM = 262.5
            source = SessionSource.NATIVE
        )
        val heavySameDayHigher = workingSet(
            sessionId = "heavy_1",
            dateIso = "2026-03-10T19:00:00Z",
            exerciseId = "bench_press",
            weight = 245f,
            reps = 5, // e1RM = 285.83 — should still be dropped when preferNative = true
            source = SessionSource.HEAVY
        )

        val preferred = StrengthCurveCalculator.buildSeriesForExercise(
            exerciseId = "bench_press",
            exerciseName = "Bench Press",
            sets = listOf(nativeSameDay, heavySameDayHigher),
            preferNativeOverHeavy = true,
            zoneId = utc
        )

        assertEquals(1, preferred.points.size)
        assertEquals(SessionSource.NATIVE, preferred.points.single().source)
        assertEquals("native_1", preferred.points.single().sessionId)
        assertEquals(262.5f, preferred.points.single().e1rm, 0.01f)
        assertFalse(preferred.includesHeavyData)

        // When preferNativeOverHeavy is disabled, the higher HEAVY set on that day can win
        val unfiltered = StrengthCurveCalculator.buildSeriesForExercise(
            exerciseId = "bench_press",
            exerciseName = "Bench Press",
            sets = listOf(nativeSameDay, heavySameDayHigher),
            preferNativeOverHeavy = false,
            zoneId = utc
        )

        assertEquals(1, unfiltered.points.size)
        assertEquals(SessionSource.HEAVY, unfiltered.points.single().source)
        assertTrue(unfiltered.includesHeavyData)
    }

    @Test
    fun heavyFillsHistoricalGaps_andDoesNotCollideAcrossDifferentExercisesOnSameDay() {
        val heavyOldGap = workingSet(
            sessionId = "heavy_old",
            dateIso = "2026-02-01T16:00:00Z",
            exerciseId = "bench_press",
            weight = 215f,
            reps = 5, // 250.83
            source = SessionSource.HEAVY
        )
        val nativeTodayBench = workingSet(
            sessionId = "native_today",
            dateIso = "2026-03-01T16:00:00Z",
            exerciseId = "bench_press",
            weight = 225f,
            reps = 5, // 262.5
            source = SessionSource.NATIVE
        )
        val heavyTodaySquat = workingSet(
            sessionId = "heavy_today",
            dateIso = "2026-03-01T18:00:00Z",
            exerciseId = "back_squat",
            weight = 315f,
            reps = 5, // 367.5
            source = SessionSource.HEAVY
        )

        val allFiltered = StrengthCurveSourceFilter.filterWorkingSetsPreferringNative(
            sets = listOf(heavyOldGap, nativeTodayBench, heavyTodaySquat),
            preferNativeOverHeavy = true,
            zoneId = utc
        )
        // Squat HEAVY on 2026-03-01 is kept because only Bench had a NATIVE log that day
        assertEquals(3, allFiltered.size)

        val benchSeries = StrengthCurveCalculator.buildSeriesForExercise(
            exerciseId = "bench_press",
            exerciseName = "Bench Press",
            sets = listOf(heavyOldGap, nativeTodayBench, heavyTodaySquat),
            preferNativeOverHeavy = true,
            zoneId = utc
        )

        assertEquals(2, benchSeries.points.size)
        assertEquals(LocalDate.of(2026, 2, 1), benchSeries.points[0].date)
        assertEquals(SessionSource.HEAVY, benchSeries.points[0].source)
        assertEquals(LocalDate.of(2026, 3, 1), benchSeries.points[1].date)
        assertEquals(SessionSource.NATIVE, benchSeries.points[1].source)
        assertTrue(benchSeries.includesHeavyData)
    }

    @Test
    fun repCapDefault12_excludesHighRepWidowmakerSets_andUncappedIncludesThem() {
        val heavySet = workingSet(
            sessionId = "s1",
            dateIso = "2026-03-05T17:00:00Z",
            exerciseId = "back_squat",
            weight = 275f,
            reps = 5 // e1RM = 320.83
        )
        val widowmakerSet = workingSet(
            sessionId = "s1",
            dateIso = "2026-03-05T17:10:00Z",
            exerciseId = "back_squat",
            weight = 225f,
            reps = 20, // e1RM = 375.0 (inflated by high reps)
            setType = SetType.WIDOWMAKER
        )
        val highRepOnlyDay = workingSet(
            sessionId = "s2",
            dateIso = "2026-03-12T17:00:00Z",
            exerciseId = "back_squat",
            weight = 230f,
            reps = 18 // > 12 cap
        )

        val capped = StrengthCurveCalculator.buildSeriesForExercise(
            exerciseId = "back_squat",
            exerciseName = "Back Squat",
            sets = listOf(heavySet, widowmakerSet, highRepOnlyDay),
            repCap = StrengthCurveCalculator.DEFAULT_REP_CAP,
            zoneId = utc
        )

        assertEquals(1, capped.points.size)
        assertEquals(5, capped.points.single().bestReps)
        assertEquals(320.83f, capped.points.single().e1rm, 0.1f)
        assertEquals(2, capped.excludedHighRepSetCount)
        assertEquals(12, capped.repCap)

        val uncapped = StrengthCurveCalculator.buildSeriesForExercise(
            exerciseId = "back_squat",
            exerciseName = "Back Squat",
            sets = listOf(heavySet, widowmakerSet, highRepOnlyDay),
            repCap = null,
            zoneId = utc
        )

        assertEquals(2, uncapped.points.size)
        assertEquals(20, uncapped.points[0].bestReps)
        assertEquals(375f, uncapped.points[0].e1rm, 0.1f)
        assertEquals(0, uncapped.excludedHighRepSetCount)
        assertNull(uncapped.repCap)
    }

    @Test
    fun emptyHistory_returnsEmptySeriesWithSafeDefaults() {
        val series = StrengthCurveCalculator.buildSeriesForExercise(
            exerciseId = "deadlift",
            exerciseName = "Deadlift",
            sets = emptyList(),
            zoneId = utc
        )

        assertTrue(series.points.isEmpty())
        assertNull(series.latestE1rm)
        assertNull(series.peakE1rm)
        assertFalse(series.progressionRate.hasEnoughData)
        assertEquals(0f, series.progressionRate.deltaE1rm, 0.001f)
        assertFalse(series.stallSignal.isStalled)
        assertFalse(series.includesHeavyData)
        assertEquals(0, series.excludedHighRepSetCount)
    }

    @Test
    fun progressionRate_calculates4To8WeekGainAndIgnoresDeloadDips() {
        val sets = listOf(
            workingSet("s1", "2026-01-01T17:00:00Z", weight = 200f, reps = 5), // 233.33 (outside 8wk window)
            workingSet("s2", "2026-02-01T17:00:00Z", weight = 225f, reps = 5), // 262.50 (anchor, 42 days prior)
            workingSet("s3", "2026-02-15T17:00:00Z", weight = 185f, reps = 5, isDeload = true), // deload dip
            workingSet("s4", "2026-03-01T17:00:00Z", weight = 235f, reps = 5), // 274.17
            workingSet("s5", "2026-03-15T17:00:00Z", weight = 240f, reps = 5)  // 280.00 (latest)
        )

        val series = StrengthCurveCalculator.buildSeriesForExercise(
            exerciseId = "bench_press",
            exerciseName = "Bench Press",
            sets = sets,
            zoneId = utc
        )

        assertTrue(series.progressionRate.hasEnoughData)
        // 280.0 - 262.5 = +17.5 lbs over 42 days (6 weeks)
        assertEquals(17.5f, series.progressionRate.deltaE1rm, 0.05f)
        assertEquals(42L, series.progressionRate.windowDays)
        assertEquals(3, series.progressionRate.sessionCount)
        assertEquals((17.5f / 262.5f) * 100f, series.progressionRate.percentChange, 0.05f)
        // Normalized per 4 weeks: 17.5 * (28 / 42) = 11.67
        assertEquals(11.67f, series.progressionRate.deltaPer4Weeks, 0.05f)
        assertFalse(series.stallSignal.isStalled)
    }

    @Test
    fun stallFlag_triggersAfterConfigurableNSessionsWithoutMeaningfulGain() {
        val flatSets = listOf(
            workingSet("s1", "2026-02-01T17:00:00Z", weight = 225f, reps = 5), // 262.5
            workingSet("s2", "2026-02-08T17:00:00Z", weight = 225f, reps = 5), // 262.5
            workingSet("s3", "2026-02-15T17:00:00Z", weight = 185f, reps = 5, isDeload = true), // ignored
            workingSet("s4", "2026-02-22T17:00:00Z", weight = 225f, reps = 5), // 262.5
            workingSet("s5", "2026-03-01T17:00:00Z", weight = 225f, reps = 5)  // 262.5
        )

        val stalledDefault = StrengthCurveCalculator.buildSeriesForExercise(
            exerciseId = "bench_press",
            exerciseName = "Bench Press",
            sets = flatSets,
            stallSessionWindow = 4,
            zoneId = utc
        )
        assertTrue(stalledDefault.stallSignal.isStalled)
        assertEquals(4, stalledDefault.stallSignal.sessionsEvaluated)

        // With configurable N = 5, only 4 non-deload sessions exist -> not stalled yet
        val insufficientWindow = StrengthCurveCalculator.buildSeriesForExercise(
            exerciseId = "bench_press",
            exerciseName = "Bench Press",
            sets = flatSets,
            stallSessionWindow = 5,
            zoneId = utc
        )
        assertFalse(insufficientWindow.stallSignal.isStalled)

        // Adding a meaningful PR on the latest session clears the stall
        val breakthrough = flatSets + workingSet("s6", "2026-03-08T17:00:00Z", weight = 235f, reps = 5)
        val cleared = StrengthCurveCalculator.buildSeriesForExercise(
            exerciseId = "bench_press",
            exerciseName = "Bench Press",
            sets = breakthrough,
            stallSessionWindow = 4,
            zoneId = utc
        )
        assertFalse(cleared.stallSignal.isStalled)
    }

    @Test
    fun buildMajorLiftSeries_returnsCanonicalMajorLiftsAndArsenalPrimaries() {
        val exercises = listOf(
            exercise("bench_press", "Barbell Bench Press", "bench_press", isPrimaryVariant = true),
            exercise("back_squat", "Barbell Back Squat", "squat", isPrimaryVariant = true),
            exercise("incline_db_press", "Incline DB Press", "incline_press", implement = Implement.DUMBBELL, isPrimaryVariant = true),
            exercise("bicep_curl", "EZ Bar Curl", "curl", implement = Implement.EZ_BAR, isPrimaryVariant = false)
        )
        val sets = listOf(
            workingSet("s1", "2026-03-01T17:00:00Z", exerciseId = "bench_press", weight = 225f, reps = 5),
            workingSet("s1", "2026-03-01T17:00:00Z", exerciseId = "back_squat", weight = 315f, reps = 5),
            workingSet("s1", "2026-03-01T17:00:00Z", exerciseId = "incline_db_press", weight = 80f, reps = 8),
            workingSet("s1", "2026-03-01T17:00:00Z", exerciseId = "bicep_curl", weight = 90f, reps = 10)
        )

        val majorSeries = StrengthCurveCalculator.buildMajorLiftSeries(
            exercises = exercises,
            sets = sets,
            zoneId = utc
        )

        assertEquals(
            listOf("bench_press", "back_squat", "incline_db_press"),
            majorSeries.map { it.exerciseId }
        )
    }
}
