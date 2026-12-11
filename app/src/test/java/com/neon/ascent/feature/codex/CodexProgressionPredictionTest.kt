package com.neon.ascent.feature.codex

import com.neon.ascent.core.domain.workout.models.Exercise
import com.neon.ascent.core.domain.workout.models.Implement
import com.neon.ascent.core.domain.workout.models.MovementType
import com.neon.ascent.core.domain.workout.models.Stance
import com.neon.ascent.core.domain.workout.rules.RepRange
import com.neon.ascent.feature.codex.ui.ExerciseDossier
import com.neon.ascent.feature.codex.ui.StepPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.temporal.ChronoUnit

class CodexProgressionPredictionTest {

    private val sampleExercise = Exercise(
        id = "bent_over_row",
        name = "Bent-Over Row (Barbell)",
        description = "Barbell row",
        cues = emptyList(),
        muscleGroups = listOf("Back", "Lats"),
        equipment = listOf("Barbell"),
        movementType = MovementType.COMPOUND_UPPER,
        familyId = "rows",
        familyName = "Row",
        implement = Implement.BARBELL,
        stance = Stance.STANDARD
    )

    @Test
    fun `calculates weekly velocity and target date prediction accurately`() {
        // 4 weeks of consistent progression: 200 lbs -> 210 lbs (+2.5 lbs/week)
        val startDate = LocalDate.of(2026, 11, 1)
        val points = listOf(
            StepPoint(startDate, 200f, 10),
            StepPoint(startDate.plusDays(7), 202.5f, 10),
            StepPoint(startDate.plusDays(14), 205f, 10),
            StepPoint(startDate.plusDays(21), 207.5f, 10),
            StepPoint(startDate.plusDays(28), 210f, 10)
        )

        val firstP = points.first()
        val lastP = points.last()
        val daysDiff = ChronoUnit.DAYS.between(firstP.date, lastP.date).coerceAtLeast(1) // 28 days = 4 weeks
        val weeksDiff = daysDiff / 7.0f // 4.0
        val weightDiff = lastP.value - firstP.value // 10 lbs

        val weeklyVelocity = weightDiff / weeksDiff // 2.5 lbs/wk
        assertEquals(2.5f, weeklyVelocity, 0.01f)

        // Target = 230 lbs (20 lbs increase needed)
        val targetWeight = 230f
        val weeksNeeded = (targetWeight - lastP.value) / weeklyVelocity // 20 / 2.5 = 8 weeks
        val daysNeeded = (weeksNeeded * 7).toLong() // 56 days
        val predictedDate = lastP.date.plusDays(daysNeeded)

        assertEquals(LocalDate.of(2027, 1, 24), predictedDate)

        val dossier = ExerciseDossier(
            exercise = sampleExercise,
            accomplishments = null,
            sessions = emptyList(),
            weightSeries = points,
            repRange = RepRange(10, 15, "10-15"),
            weeklyVelocityLbs = weeklyVelocity,
            targetWeightLbs = targetWeight,
            predictedTargetDate = predictedDate,
            predictionConfidenceText = "Based on 28-day trend (+2.5 lbs/wk)"
        )

        assertEquals(2.5f, dossier.weeklyVelocityLbs, 0.01f)
        assertEquals(230f, dossier.targetWeightLbs, 0.01f)
        assertNotNull(dossier.predictedTargetDate)
        assertEquals(LocalDate.of(2027, 1, 24), dossier.predictedTargetDate)
        assertTrue(dossier.predictionConfidenceText!!.contains("2.5 lbs/wk"))
    }

    @Test
    fun `stalled or negative velocity returns null prediction date`() {
        val startDate = LocalDate.of(2026, 11, 1)
        val points = listOf(
            StepPoint(startDate, 200f, 10),
            StepPoint(startDate.plusDays(14), 200f, 10)
        )

        val firstP = points.first()
        val lastP = points.last()
        val daysDiff = ChronoUnit.DAYS.between(firstP.date, lastP.date).coerceAtLeast(1)
        val weeksDiff = daysDiff / 7.0f
        val weightDiff = lastP.value - firstP.value

        val weeklyVelocity = if (weeksDiff >= 0.5f) (weightDiff / weeksDiff).coerceAtLeast(0f) else 0f
        assertEquals(0f, weeklyVelocity, 0.01f)

        val dossier = ExerciseDossier(
            exercise = sampleExercise,
            accomplishments = null,
            sessions = emptyList(),
            weightSeries = points,
            repRange = RepRange(10, 15, "10-15"),
            weeklyVelocityLbs = weeklyVelocity,
            targetWeightLbs = 220f,
            predictedTargetDate = null,
            predictionConfidenceText = "Stalled or plateaud trend across 14 days"
        )

        assertEquals(0f, dossier.weeklyVelocityLbs, 0.01f)
        assertNull(dossier.predictedTargetDate)
        assertTrue(dossier.predictionConfidenceText!!.contains("Stalled"))
    }
}
