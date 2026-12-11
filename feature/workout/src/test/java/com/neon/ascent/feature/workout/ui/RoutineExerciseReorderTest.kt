package com.neon.ascent.feature.workout.ui

import com.neon.ascent.core.domain.workout.models.Exercise
import com.neon.ascent.core.domain.workout.models.Implement
import com.neon.ascent.core.domain.workout.models.RoutineExercise
import com.neon.ascent.core.domain.workout.models.RoutineSet
import com.neon.ascent.core.domain.workout.models.SetLog
import com.neon.ascent.core.domain.workout.models.SetType
import com.neon.ascent.core.domain.workout.models.WorkoutLog
import com.neon.ascent.core.domain.workout.models.WorkoutRoutine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RoutineExerciseReorderTest {

    private fun testExercise(id: String, name: String) = Exercise(
        id = id,
        name = name,
        description = name,
        cues = emptyList(),
        muscleGroups = listOf("chest"),
        equipment = listOf("barbell"),
        familyId = id,
        familyName = name,
        implement = Implement.BARBELL
    )

    private val bench = RoutineExercise(
        exercise = testExercise("bench", "Bench Press"),
        sets = listOf(RoutineSet(type = SetType.NORMAL, weight = 185f, reps = 8))
    )
    private val squat = RoutineExercise(
        exercise = testExercise("squat", "Back Squat"),
        sets = listOf(
            RoutineSet(type = SetType.WARMUP, weight = 135f, reps = 5),
            RoutineSet(type = SetType.NORMAL, weight = 225f, reps = 5)
        )
    )
    private val row = RoutineExercise(
        exercise = testExercise("row", "Barbell Row"),
        sets = listOf(RoutineSet(type = SetType.NORMAL, weight = 155f, reps = 10))
    )

    @Test
    fun `withNewRoutineExerciseMoved reorders exercises and keys together`() {
        val initial = WorkoutUiState(
            isCreatingRoutine = true,
            newRoutineExercises = listOf(bench, squat, row),
            newRoutineExerciseKeys = listOf("k_bench", "k_squat", "k_row")
        )

        val movedDown = initial.withNewRoutineExerciseMoved(fromIndex = 0, toIndex = 2)
        assertEquals(listOf(squat, row, bench), movedDown.newRoutineExercises)
        assertEquals(listOf("k_squat", "k_row", "k_bench"), movedDown.newRoutineExerciseKeys)

        val movedBackUp = movedDown.withNewRoutineExerciseMoved(fromIndex = 2, toIndex = 1)
        assertEquals(listOf(squat, bench, row), movedBackUp.newRoutineExercises)
        assertEquals(listOf("k_squat", "k_bench", "k_row"), movedBackUp.newRoutineExerciseKeys)
    }

    @Test
    fun `withNewRoutineExerciseMoved ignores out-of-bounds or same-index moves`() {
        val initial = WorkoutUiState(
            isCreatingRoutine = true,
            newRoutineExercises = listOf(bench, squat),
            newRoutineExerciseKeys = listOf("k_bench", "k_squat")
        )

        assertEquals(initial, initial.withNewRoutineExerciseMoved(1, 1))
        assertEquals(initial, initial.withNewRoutineExerciseMoved(-1, 1))
        assertEquals(initial, initial.withNewRoutineExerciseMoved(0, 2))
    }

    @Test
    fun `withNewRoutineExerciseMoved reorders augment exercises when creating augment`() {
        val initial = WorkoutUiState(
            isCreatingAugment = true,
            newRoutineExercises = listOf(bench, squat),
            newRoutineExerciseKeys = listOf("r_bench", "r_squat"),
            newAugmentExercises = listOf(bench, squat, row),
            newAugmentExerciseKeys = listOf("a_bench", "a_squat", "a_row")
        )

        val next = initial.withNewRoutineExerciseMoved(fromIndex = 2, toIndex = 0)
        assertEquals(listOf(row, bench, squat), next.newAugmentExercises)
        assertEquals(listOf("a_row", "a_bench", "a_squat"), next.newAugmentExerciseKeys)
        assertEquals(listOf(bench, squat), next.newRoutineExercises)
    }

    @Test
    fun `withNewRoutineExerciseRemoved removes exact duplicate instance and matching key`() {
        val firstBench = bench.copy()
        val secondBench = bench.copy()
        val initial = WorkoutUiState(
            isCreatingRoutine = true,
            newRoutineExercises = listOf(firstBench, squat, secondBench),
            newRoutineExerciseKeys = listOf("k1", "k2", "k3")
        )

        val next = initial.withNewRoutineExerciseRemoved(secondBench)
        assertEquals(listOf(firstBench, squat), next.newRoutineExercises)
        assertEquals(listOf("k1", "k2"), next.newRoutineExerciseKeys)
    }

    @Test
    fun `findRoutineReorderSwapTarget handles short card dragged over tall card without oscillation`() {
        // Before swap: short card A (150px) at [0, 150], tall card B (350px) at [150, 500] (midpoint 325)
        val beforeSwap = listOf(
            ReorderableItemBounds(index = 0, offset = 0, size = 150),
            ReorderableItemBounds(index = 1, offset = 150, size = 350)
        )

        // Dragged bottom = 170 + 150 = 320 <= 325 -> no swap yet
        assertNull(
            findRoutineReorderSwapTarget(
                currentIndex = 0,
                draggedTop = 170f,
                draggedSize = 150,
                visibleItems = beforeSwap,
                itemCount = 2
            )
        )

        // Dragged bottom = 176 + 150 = 326 > 325 -> swap down to index 1
        assertEquals(
            1,
            findRoutineReorderSwapTarget(
                currentIndex = 0,
                draggedTop = 176f,
                draggedSize = 150,
                visibleItems = beforeSwap,
                itemCount = 2
            )
        )

        // Immediately after swap: B at [0, 350] (midpoint 175), A at [350, 500].
        // A is still visually at draggedTop = 176f -> must NOT swap back up (176 >= 175)
        val afterSwap = listOf(
            ReorderableItemBounds(index = 0, offset = 0, size = 350),
            ReorderableItemBounds(index = 1, offset = 350, size = 150)
        )
        assertNull(
            findRoutineReorderSwapTarget(
                currentIndex = 1,
                draggedTop = 176f,
                draggedSize = 150,
                visibleItems = afterSwap,
                itemCount = 2
            )
        )

        // Dragging slightly back up past 175 -> swaps cleanly back to index 0
        assertEquals(
            0,
            findRoutineReorderSwapTarget(
                currentIndex = 1,
                draggedTop = 174f,
                draggedSize = 150,
                visibleItems = afterSwap,
                itemCount = 2
            )
        )
    }

    @Test
    fun `findRoutineReorderSwapTarget handles tall card dragged over short card without oscillation`() {
        // Before swap: tall card A (400px) at [0, 400], short card B (100px) at [400, 500] (midpoint 450)
        val beforeSwap = listOf(
            ReorderableItemBounds(index = 0, offset = 0, size = 400),
            ReorderableItemBounds(index = 1, offset = 400, size = 100)
        )

        // Dragged bottom = 51 + 400 = 451 > 450 -> swap down to index 1
        assertEquals(
            1,
            findRoutineReorderSwapTarget(
                currentIndex = 0,
                draggedTop = 51f,
                draggedSize = 400,
                visibleItems = beforeSwap,
                itemCount = 2
            )
        )

        // Immediately after swap: B at [0, 100] (midpoint 50), A at [100, 500].
        // A is still visually at draggedTop = 51f -> must NOT swap back up (51 >= 50)
        val afterSwap = listOf(
            ReorderableItemBounds(index = 0, offset = 0, size = 100),
            ReorderableItemBounds(index = 1, offset = 100, size = 400)
        )
        assertNull(
            findRoutineReorderSwapTarget(
                currentIndex = 1,
                draggedTop = 51f,
                draggedSize = 400,
                visibleItems = afterSwap,
                itemCount = 2
            )
        )
    }

    @Test
    fun `findRoutineReorderSwapTarget ignores non-exercise items past itemCount`() {
        // 2 exercises + 1 augment item at index 2
        val visibleItems = listOf(
            ReorderableItemBounds(index = 0, offset = 0, size = 200),
            ReorderableItemBounds(index = 1, offset = 200, size = 200),
            ReorderableItemBounds(index = 2, offset = 400, size = 120)
        )

        assertNull(
            findRoutineReorderSwapTarget(
                currentIndex = 1,
                draggedTop = 350f,
                draggedSize = 200,
                visibleItems = visibleItems,
                itemCount = 2
            )
        )
    }

    @Test
    fun `withWorkoutLogMoved reorders logs, updates order fields, and syncs activeRoutine exercises`() {
        val logBench = WorkoutLog(id = "log_bench", sessionId = "s1", exerciseId = "bench", order = 0, exerciseName = "Bench Press")
        val logSquat = WorkoutLog(id = "log_squat", sessionId = "s1", exerciseId = "squat", order = 1, exerciseName = "Back Squat")
        val logRow = WorkoutLog(id = "log_row", sessionId = "s1", exerciseId = "row", order = 2, exerciseName = "Barbell Row")
        val setBench = listOf(SetLog(id = "set_1", workoutLogId = "log_bench", weight = 185f, reps = 8))
        val routine = WorkoutRoutine(
            id = "r1",
            name = "Full Body",
            exercises = listOf(bench, squat, row)
        )
        val initial = WorkoutUiState(
            logs = listOf(logBench to setBench, logSquat to emptyList(), logRow to emptyList()),
            activeRoutine = routine
        )

        val moved = initial.withWorkoutLogMoved(fromIndex = 0, toIndex = 2)

        assertEquals(listOf("log_squat", "log_row", "log_bench"), moved.logs.map { it.first.id })
        assertEquals(listOf(0, 1, 2), moved.logs.map { it.first.order })
        assertEquals(setBench, moved.logs[2].second)
        assertEquals(listOf("squat", "row", "bench"), moved.activeRoutine?.exercises?.map { it.exercise.id })
    }

    @Test
    fun `withWorkoutLogMoved ignores same-index and out-of-bounds moves`() {
        val logBench = WorkoutLog(id = "log_bench", sessionId = "s1", exerciseId = "bench", order = 0, exerciseName = "Bench Press")
        val logSquat = WorkoutLog(id = "log_squat", sessionId = "s1", exerciseId = "squat", order = 1, exerciseName = "Back Squat")
        val initial = WorkoutUiState(
            logs = listOf(logBench to emptyList(), logSquat to emptyList())
        )

        assertEquals(initial, initial.withWorkoutLogMoved(0, 0))
        assertEquals(initial, initial.withWorkoutLogMoved(-1, 1))
        assertEquals(initial, initial.withWorkoutLogMoved(0, 5))
    }
}
