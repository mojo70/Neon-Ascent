package com.neon.ascent.feature.workout.ui

import com.neon.ascent.core.domain.workout.models.SetLog
import com.neon.ascent.core.domain.workout.models.WorkoutLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ActiveExerciseResolutionTest {

    private fun logWithSets(
        id: String,
        order: Int,
        completedFlags: List<Boolean>
    ): Pair<WorkoutLog, List<SetLog>> {
        val log = WorkoutLog(
            id = id,
            sessionId = "session-1",
            exerciseId = "ex-$id",
            order = order,
            exerciseName = "Exercise $id"
        )
        val sets = completedFlags.mapIndexed { idx, done ->
            SetLog(
                id = "$id-set-$idx",
                workoutLogId = id,
                weight = 100f,
                reps = 10,
                isCompleted = done
            )
        }
        return log to sets
    }

    @Test
    fun `returns null when workout has no logs`() {
        val resolved = resolveActiveExerciseLogId(
            logs = emptyList(),
            currentActiveLogId = "log-1",
            persistedLogId = "log-1",
            lastCompletedSetId = "set-1"
        )
        assertNull(resolved)
    }

    @Test
    fun `preserves currentActiveLogId when present in logs`() {
        val logs = listOf(
            logWithSets("log-1", 0, listOf(true, true)),
            logWithSets("log-2", 1, listOf(true, false)),
            logWithSets("log-3", 2, listOf(false, false))
        )

        val resolved = resolveActiveExerciseLogId(
            logs = logs,
            currentActiveLogId = "log-3",
            persistedLogId = "log-2",
            lastCompletedSetId = "log-2-set-0"
        )
        assertEquals("log-3", resolved)
    }

    @Test
    fun `restores persistedLogId after process death when currentActiveLogId is null`() {
        val logs = listOf(
            logWithSets("log-1", 0, listOf(true, true)),
            logWithSets("log-2", 1, listOf(true, false)),
            logWithSets("log-3", 2, listOf(false, false))
        )

        val resolved = resolveActiveExerciseLogId(
            logs = logs,
            currentActiveLogId = null,
            persistedLogId = "log-2",
            lastCompletedSetId = null
        )
        assertEquals("log-2", resolved)
    }

    @Test
    fun `falls back to log owning lastCompletedSetId during rest timer when ids are missing`() {
        val logs = listOf(
            logWithSets("log-1", 0, listOf(true, true)),
            logWithSets("log-2", 1, listOf(true, true)),
            logWithSets("log-3", 2, listOf(false, false))
        )

        val resolved = resolveActiveExerciseLogId(
            logs = logs,
            currentActiveLogId = null,
            persistedLogId = "stale-from-old-session",
            lastCompletedSetId = "log-2-set-1"
        )
        assertEquals("log-2", resolved)
    }

    @Test
    fun `falls back to in-progress exercise when no persisted id exists`() {
        val logs = listOf(
            logWithSets("log-1", 0, listOf(true, true)),
            logWithSets("log-2", 1, listOf(true, false)),
            logWithSets("log-3", 2, listOf(false, false))
        )

        val resolved = resolveActiveExerciseLogId(
            logs = logs,
            currentActiveLogId = null,
            persistedLogId = null,
            lastCompletedSetId = null
        )
        assertEquals("log-2", resolved)
    }

    @Test
    fun `falls back to first exercise with uncompleted sets when prior exercises are finished`() {
        val logs = listOf(
            logWithSets("log-1", 0, listOf(true, true)),
            logWithSets("log-2", 1, listOf(true, true)),
            logWithSets("log-3", 2, listOf(false, false))
        )

        val resolved = resolveActiveExerciseLogId(
            logs = logs,
            currentActiveLogId = null,
            persistedLogId = null,
            lastCompletedSetId = null
        )
        assertEquals("log-3", resolved)
    }

    @Test
    fun `lands on first exercise for brand new workout with no completed sets`() {
        val logs = listOf(
            logWithSets("log-1", 0, listOf(false, false)),
            logWithSets("log-2", 1, listOf(false, false))
        )

        val resolved = resolveActiveExerciseLogId(
            logs = logs,
            currentActiveLogId = null,
            persistedLogId = null,
            lastCompletedSetId = null
        )
        assertEquals("log-1", resolved)
    }

    @Test
    fun `withEmptyWorkoutStarted clears stale activeExerciseLogId`() {
        val prior = WorkoutUiState(activeExerciseLogId = "log-old")
        val next = prior.withEmptyWorkoutStarted(createEmptyWorkoutSession("empty-new"))
        assertNull(next.activeExerciseLogId)
    }
}
