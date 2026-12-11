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

    @Test
    fun `evaluateAccomplishments ignores stretch hold durations and partial sets for e1RM`() {
        val completedSets = listOf(
            SetLog(
                id = "set_1",
                workoutLogId = "log_1",
                reps = 5,
                weight = 330f,
                isCompleted = true,
                type = SetType.NORMAL
            ),
            SetLog(
                id = "set_partial",
                workoutLogId = "log_1",
                reps = 3,
                weight = 330f,
                isCompleted = true,
                type = SetType.PARTIAL,
                isLengthenedPartial = true
            ),
            SetLog(
                id = "set_stretch",
                workoutLogId = "log_1",
                reps = 45, // 45 seconds hold duration
                weight = 330f,
                isCompleted = true,
                type = SetType.STRETCH,
                isLoadedStretch = true,
                stretchDurationSeconds = 45
            )
        )

        val accomplishments = AccomplishmentEngine.evaluateAccomplishments(
            exerciseId = "rdl_barbell",
            currentAccomplishments = null,
            completedSets = completedSets,
            sessionDate = Instant.now()
        )

        // Expected e1RM from 5 reps @ 330 lbs = 330 * (1 + 5/30) = 385 lbs
        // If 45s stretch hold was evaluated as 45 reps, e1RM would be 825 lbs
        assertEquals(385f, accomplishments.maxEstimatedOneRepMax, 0.01f)
        assertEquals(330f, accomplishments.maxOneRepMaxWeight, 0.01f)
        assertEquals(5, accomplishments.maxOneRepMaxReps)
    }

    @Test
    fun `evaluateAccomplishments excludes stretch hold durations from session volume`() {
        val completedSets = listOf(
            SetLog(
                id = "set_1",
                workoutLogId = "log_1",
                reps = 5,
                weight = 330f,
                isCompleted = true,
                type = SetType.NORMAL
            ),
            SetLog(
                id = "set_stretch",
                workoutLogId = "log_1",
                reps = 45, // 45 seconds hold duration
                weight = 330f,
                isCompleted = true,
                type = SetType.STRETCH,
                isLoadedStretch = true,
                stretchDurationSeconds = 45
            )
        )

        val accomplishments = AccomplishmentEngine.evaluateAccomplishments(
            exerciseId = "rdl_barbell",
            currentAccomplishments = null,
            completedSets = completedSets,
            sessionDate = Instant.now()
        )

        // Expected session volume = 5 reps * 330 lbs = 1650 lbs (excluding 45s * 330 lbs stretch hold)
        assertEquals(1650f, accomplishments.maxSessionVolume, 0.01f)
    }

    @Test
    fun `evaluateAccomplishments excludes legacy stretchDurationSeconds and isWarmup flags`() {
        val completedSets = listOf(
            SetLog(
                id = "set_warmup",
                workoutLogId = "log_1",
                reps = 12,
                weight = 135f,
                isCompleted = true,
                type = SetType.NORMAL,
                isWarmup = true
            ),
            SetLog(
                id = "set_work",
                workoutLogId = "log_1",
                reps = 5,
                weight = 330f,
                isCompleted = true,
                type = SetType.NORMAL
            ),
            SetLog(
                id = "set_legacy_stretch",
                workoutLogId = "log_1",
                reps = 45,
                weight = 330f,
                isCompleted = true,
                type = SetType.NORMAL,
                isLoadedStretch = false,
                stretchDurationSeconds = 45
            )
        )

        val accomplishments = AccomplishmentEngine.evaluateAccomplishments(
            exerciseId = "rdl_barbell",
            currentAccomplishments = null,
            completedSets = completedSets,
            sessionDate = Instant.now()
        )

        assertEquals(385f, accomplishments.maxEstimatedOneRepMax, 0.01f)
        assertEquals(1650f, accomplishments.maxSessionVolume, 0.01f)
    }

    @Test
    fun `hasAnyAccomplishment preserves bodyweight-only working sets and rejects empty records`() {
        val bwAcc = AccomplishmentEngine.evaluateAccomplishments(
            exerciseId = "pullup_bodyweight",
            currentAccomplishments = null,
            completedSets = listOf(
                SetLog(
                    id = "bw_1",
                    workoutLogId = "log_1",
                    reps = 10,
                    weight = 0f,
                    isCompleted = true,
                    type = SetType.NORMAL
                )
            ),
            sessionDate = Instant.now()
        )
        org.junit.Assert.assertTrue(AccomplishmentEngine.hasAnyAccomplishment(bwAcc))

        val stretchOnlyAcc = AccomplishmentEngine.evaluateAccomplishments(
            exerciseId = "rdl_barbell",
            currentAccomplishments = null,
            completedSets = listOf(
                SetLog(
                    id = "s_1",
                    workoutLogId = "log_1",
                    reps = 45,
                    weight = 330f,
                    isCompleted = true,
                    type = SetType.STRETCH,
                    isLoadedStretch = true,
                    stretchDurationSeconds = 45
                )
            ),
            sessionDate = Instant.now()
        )
        org.junit.Assert.assertFalse(AccomplishmentEngine.hasAnyAccomplishment(stretchOnlyAcc))
    }
}
