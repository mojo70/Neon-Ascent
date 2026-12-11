package com.neon.ascent.feature.workout.ui

import com.neon.ascent.core.domain.workout.models.ProtocolUiMode
import com.neon.ascent.core.domain.workout.models.RestPausePhase
import com.neon.ascent.core.domain.workout.models.SetLog
import com.neon.ascent.core.domain.workout.models.WorkoutLayoutMode
import com.neon.ascent.core.domain.workout.models.WorkoutLog
import com.neon.ascent.core.domain.workout.models.WorkoutProtocol
import com.neon.ascent.core.domain.workout.models.WorkoutRoutine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EmptyWorkoutTest {

    @Test
    fun `createEmptyWorkoutSession creates standalone non-deload GENERAL session`() {
        val session = createEmptyWorkoutSession(sessionId = "empty-1")

        assertEquals("empty-1", session.id)
        assertEquals(WorkoutProtocol.GENERAL, session.protocol)
        assertFalse(session.isDeload)
        assertNull(session.protocolDayType)
        assertNull(session.cycleId)
    }

    @Test
    fun `withEmptyWorkoutStarted clears prior routine, logs, and stale cluster UI mode`() {
        val staleRoutine = WorkoutRoutine(
            id = "custom_general",
            name = "My Custom Plan",
            protocol = WorkoutProtocol.GENERAL
        )
        val priorState = WorkoutUiState(
            activeRoutine = staleRoutine,
            logs = listOf(
                WorkoutLog(
                    id = "log_old",
                    sessionId = "old",
                    exerciseId = "bench",
                    order = 0,
                    exerciseName = "Bench"
                ) to listOf(SetLog(id = "set_old", workoutLogId = "log_old", weight = 135f, reps = 8))
            ),
            isLoading = true,
            currentUiMode = ProtocolUiMode.CLUSTER,
            workoutDurationSeconds = 900,
            isPaused = true,
            workoutPhase = RestPausePhase.MINI_SET_2,
            layoutMode = WorkoutLayoutMode.FOCUS
        )

        val session = createEmptyWorkoutSession(sessionId = "empty-2")
        val next = priorState.withEmptyWorkoutStarted(session)

        assertEquals(session, next.session)
        assertNull(next.activeRoutine)
        assertTrue(next.logs.isEmpty())
        assertFalse(next.isLoading)
        assertEquals(ProtocolUiMode.LINEAR, next.currentUiMode)
        assertEquals(0L, next.workoutDurationSeconds)
        assertFalse(next.isPaused)
        assertTrue(next.previousLogs.isEmpty())
        assertEquals(RestPausePhase.NOT_ACTIVE, next.workoutPhase)
        assertEquals(WorkoutLayoutMode.FOCUS, next.layoutMode)
    }

    @Test
    fun `resolveFocusSelectedIndex selects newly added exercise in focus mode`() {
        // Adding first exercise from empty workout
        val (firstIdx, firstPending) = resolveFocusSelectedIndex(
            currentIndex = 0,
            pendingTargetIndex = 0,
            logCount = 1
        )
        assertEquals(0, firstIdx)
        assertNull(firstPending)

        // Adding second exercise while viewing exercise 0
        val (secondIdx, secondPending) = resolveFocusSelectedIndex(
            currentIndex = 0,
            pendingTargetIndex = 1,
            logCount = 2
        )
        assertEquals(1, secondIdx)
        assertNull(secondPending)
    }

    @Test
    fun `resolveFocusSelectedIndex lands on first exercise of injected augment and stays there`() {
        val (idxAfterFirstInsert, pendingAfterFirst) = resolveFocusSelectedIndex(
            currentIndex = 0,
            pendingTargetIndex = 2,
            logCount = 3
        )
        assertEquals(2, idxAfterFirstInsert)
        assertNull(pendingAfterFirst)

        val (idxAfterSecondInsert, pendingAfterSecond) = resolveFocusSelectedIndex(
            currentIndex = idxAfterFirstInsert,
            pendingTargetIndex = pendingAfterFirst,
            logCount = 4
        )
        assertEquals(2, idxAfterSecondInsert)
        assertNull(pendingAfterSecond)
    }

    @Test
    fun `resolveFocusSelectedIndex clamps safely when removing exercises down to empty`() {
        val (clampedIdx, _) = resolveFocusSelectedIndex(
            currentIndex = 2,
            pendingTargetIndex = null,
            logCount = 2
        )
        assertEquals(1, clampedIdx)

        val (emptyIdx, emptyPending) = resolveFocusSelectedIndex(
            currentIndex = 0,
            pendingTargetIndex = null,
            logCount = 0
        )
        assertEquals(0, emptyIdx)
        assertNull(emptyPending)
    }
}
