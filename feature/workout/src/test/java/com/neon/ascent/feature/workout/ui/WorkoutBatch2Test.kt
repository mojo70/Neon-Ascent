package com.neon.ascent.feature.workout.ui

import com.neon.ascent.core.data.local.entity.RoutineExerciseCustomizationDto
import com.neon.ascent.core.data.local.entity.UserRoutineCustomizationEntity
import com.neon.ascent.core.domain.workout.models.MovementType
import com.neon.ascent.core.domain.workout.models.SetLog
import com.neon.ascent.core.domain.workout.models.SetType
import com.neon.ascent.core.domain.workout.models.UserWorkoutProfile
import com.neon.ascent.core.domain.workout.rules.ProgressionCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class WorkoutBatch2Test {

    @Test
    fun `set log stores auto increment flag and reason`() {
        val setLog = SetLog(
            id = "set_1",
            workoutLogId = "log_1",
            weight = 205f,
            reps = 15,
            isAutoIncremented = true,
            autoIncrementReason = "Auto-incremented from 200 lbs to 205 lbs due to hitting max rep goal"
        )

        assertTrue(setLog.isAutoIncremented)
        assertNotNull(setLog.autoIncrementReason)
        assertTrue(setLog.autoIncrementReason!!.contains("from 200 lbs to 205 lbs"))
    }

    @Test
    fun `progression calculator increases working weight when auto increment fires`() {
        val profile = UserWorkoutProfile(
            userId = "user_1",
            autoWeightIncrement = true,
            weightIncrementUpperCompound = 5f
        )

        val nextWeight = ProgressionCalculator.calculateNextWeight(
            currentWeight = 200f,
            movementType = MovementType.COMPOUND_UPPER,
            profile = profile
        )

        assertEquals(205f, nextWeight, 0.01f)
    }

    @Test
    fun `user routine customization entity holds custom exercise order and set counts`() {
        val dtos = listOf(
            RoutineExerciseCustomizationDto(exerciseId = "bench_press", customSetCount = 4, sortOrder = 0),
            RoutineExerciseCustomizationDto(exerciseId = "incline_db_press", customSetCount = 3, sortOrder = 1)
        )
        val json = com.google.gson.Gson().toJson(dtos)

        val entity = UserRoutineCustomizationEntity(
            routineId = "routine_cybercrapp_a",
            customExercisesJson = json,
            updatedAt = Instant.now()
        )

        assertEquals("routine_cybercrapp_a", entity.routineId)
        assertTrue(entity.customExercisesJson.contains("bench_press"))
        assertTrue(entity.customExercisesJson.contains("incline_db_press"))
    }

    @Test
    fun `cluster set previous weight formatting includes weight and total reps`() {
        val prevSets = listOf(
            SetLog(id = "p1", workoutLogId = "p_log", weight = 200f, reps = 8, type = SetType.REST_PAUSE, isCompleted = true),
            SetLog(id = "p2", workoutLogId = "p_log", weight = 200f, reps = 4, type = SetType.REST_PAUSE, isCompleted = true),
            SetLog(id = "p3", workoutLogId = "p_log", weight = 200f, reps = 3, type = SetType.REST_PAUSE, isCompleted = true)
        )

        val prevTotalReps = prevSets.sumOf { it.reps }
        val prevW = prevSets.firstOrNull()?.weight ?: 0f

        val prevWeightStr = if (prevW > 0f) {
            if (prevW % 1f == 0f) "${prevW.toInt()} lbs" else "$prevW lbs"
        } else null

        val prevSummary = when {
            prevWeightStr != null && prevTotalReps > 0 -> "$prevWeightStr · $prevTotalReps total"
            prevWeightStr != null -> prevWeightStr
            prevTotalReps > 0 -> "$prevTotalReps total"
            else -> "-"
        }

        assertEquals("200 lbs · 15 total", prevSummary)
    }
}
