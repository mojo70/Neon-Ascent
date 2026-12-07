package com.neon.ascent.core.domain.workout.rules

import com.neon.ascent.core.domain.workout.models.SetLog
import com.neon.ascent.core.domain.workout.models.SetType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.time.Instant

class AccomplishmentEngineTest {

    @Test
    fun `evaluateAccomplishments handles bodyweight sets with 0 lbs added weight`() {
        val completedSets = listOf(
            SetLog(
                id = "set_1",
                workoutLogId = "log_1",
                reps = 10,
                weight = 0f,
                isCompleted = true,
                type = SetType.NORMAL
            )
        )

        val accomplishments = AccomplishmentEngine.evaluateAccomplishments(
            exerciseId = "pullup_bodyweight",
            currentAccomplishments = null,
            completedSets = completedSets,
            sessionDate = Instant.now()
        )

        assertEquals("pullup_bodyweight", accomplishments.exerciseId)
        assertEquals(0f, accomplishments.heaviestWeight, 0.01f)
        assertEquals(10, accomplishments.heaviestWeightReps)
        assertNotNull(accomplishments.heaviestWeightDate)
    }

    @Test
    fun `calculateEstimatedOneRepMax uses Epley formula correctly`() {
        // Epley formula: weight * (1 + reps / 30)
        // 50 lbs * (1 + 10 / 30) = 66.6667 lbs
        val e1rmAdded = AccomplishmentEngine.calculateEstimatedOneRepMax(50f, 10)
        assertEquals(66.6667f, e1rmAdded, 0.01f)

        // Total system load (215 lbs bodyweight + 50 lbs added = 265 lbs)
        // 265 lbs * (1 + 10 / 30) = 353.3333 lbs
        val e1rmTotal = AccomplishmentEngine.calculateEstimatedOneRepMax(265f, 10)
        assertEquals(353.3333f, e1rmTotal, 0.01f)
    }
}
