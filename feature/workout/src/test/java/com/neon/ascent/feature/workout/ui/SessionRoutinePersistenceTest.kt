package com.neon.ascent.feature.workout.ui

import com.neon.ascent.core.domain.workout.models.Exercise
import com.neon.ascent.core.domain.workout.models.Implement
import com.neon.ascent.core.domain.workout.models.ProtocolDayType
import com.neon.ascent.core.domain.workout.models.RoutineExercise
import com.neon.ascent.core.domain.workout.models.RoutineSet
import com.neon.ascent.core.domain.workout.models.SetLog
import com.neon.ascent.core.domain.workout.models.SetType
import com.neon.ascent.core.domain.workout.models.WorkoutLog
import com.neon.ascent.core.domain.workout.models.WorkoutProtocol
import com.neon.ascent.core.domain.workout.models.WorkoutRoutine
import com.neon.ascent.core.domain.workout.models.WorkoutSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionRoutinePersistenceTest {

    private fun exercise(id: String, name: String) = Exercise(
        id = id,
        name = name,
        description = "",
        cues = emptyList(),
        muscleGroups = listOf("Chest"),
        equipment = listOf("Barbell"),
        familyId = id,
        familyName = name,
        implement = Implement.BARBELL
    )

    private val bench = exercise("bench_press", "Bench Press")
    private val ohp = exercise("military_press", "Military Press")
    private val tricep = exercise("db_tricep_extension", "DB Tricep Extension")
    private val cableFly = exercise("cable_fly", "Cable Fly")
    private val inclineDb = exercise("incline_db_press", "Incline DB Press")
    private val calfRaise = exercise("calf_raise", "Calf Raise")

    private val cyberCrappPushA = WorkoutRoutine(
        id = "routine_cybercrapp_a",
        name = "CyberCrapp A (Push)",
        protocol = WorkoutProtocol.CYBER_CRAPP,
        isSystem = true,
        isAddedToLibrary = false,
        exercises = listOf(
            RoutineExercise(
                exercise = bench,
                sets = listOf(
                    RoutineSet(type = SetType.WARMUP),
                    RoutineSet(type = SetType.WARMUP),
                    RoutineSet(type = SetType.REST_PAUSE)
                )
            ),
            RoutineExercise(
                exercise = ohp,
                sets = listOf(
                    RoutineSet(type = SetType.WARMUP),
                    RoutineSet(type = SetType.WARMUP),
                    RoutineSet(type = SetType.REST_PAUSE)
                )
            ),
            RoutineExercise(
                exercise = tricep,
                sets = listOf(
                    RoutineSet(type = SetType.WARMUP),
                    RoutineSet(type = SetType.WARMUP),
                    RoutineSet(type = SetType.REST_PAUSE)
                )
            )
        )
    )

    private fun cyberCrappExpandedSets(logId: String, weight: Float = 185f): List<SetLog> = listOf(
        SetLog(id = "${logId}_w1", workoutLogId = logId, weight = 95f, reps = 8, type = SetType.WARMUP, isCompleted = true),
        SetLog(id = "${logId}_w2", workoutLogId = logId, weight = 135f, reps = 5, type = SetType.WARMUP, isCompleted = true),
        SetLog(id = "${logId}_rp1", workoutLogId = logId, weight = weight, reps = 8, type = SetType.REST_PAUSE, clusterMiniSetIndex = 1, goalReps = "11-15", isCompleted = true),
        SetLog(id = "${logId}_rp2", workoutLogId = logId, weight = weight, reps = 4, type = SetType.REST_PAUSE, clusterMiniSetIndex = 2, goalReps = "11-15", isCompleted = true),
        SetLog(id = "${logId}_rp3", workoutLogId = logId, weight = weight, reps = 3, type = SetType.REST_PAUSE, clusterMiniSetIndex = 3, goalReps = "11-15", isCompleted = true)
    )

    @Test
    fun `unmodified CyberCrapp session with clusters, finishers, stretches, and attached augments is not flagged as modified`() {
        val benchSets = cyberCrappExpandedSets("log_1") + listOf(
            SetLog(id = "p1", workoutLogId = "log_1", weight = 185f, reps = 6, type = SetType.PARTIAL, isLengthenedPartial = true, isCompleted = true),
            SetLog(id = "s1", workoutLogId = "log_1", weight = 185f, reps = 60, type = SetType.STRETCH, isLoadedStretch = true, isCompleted = true)
        )
        val logs = listOf(
            WorkoutLog(id = "log_1", sessionId = "s1", exerciseId = bench.id, order = 0, exerciseName = bench.name) to benchSets,
            WorkoutLog(id = "log_2", sessionId = "s1", exerciseId = ohp.id, order = 1, exerciseName = ohp.name) to cyberCrappExpandedSets("log_2"),
            WorkoutLog(id = "log_3", sessionId = "s1", exerciseId = tricep.id, order = 2, exerciseName = tricep.name) to cyberCrappExpandedSets("log_3"),
            WorkoutLog(
                id = "log_aug",
                sessionId = "s1",
                exerciseId = calfRaise.id,
                order = 3,
                exerciseName = calfRaise.name,
                augmentId = "aug_calves",
                augmentName = "Calves"
            ) to listOf(
                SetLog(id = "aug_s1", workoutLogId = "log_aug", weight = 100f, reps = 15, type = SetType.NORMAL, isCompleted = true)
            )
        )

        assertFalse(isRoutineModifiedFromSession(cyberCrappPushA, logs))
    }

    @Test
    fun `adding an exercise during a session is detected and saved to the updated routine`() {
        val logs = listOf(
            WorkoutLog(id = "log_1", sessionId = "s1", exerciseId = bench.id, order = 0, exerciseName = bench.name) to cyberCrappExpandedSets("log_1"),
            WorkoutLog(id = "log_2", sessionId = "s1", exerciseId = ohp.id, order = 1, exerciseName = ohp.name) to cyberCrappExpandedSets("log_2"),
            WorkoutLog(id = "log_3", sessionId = "s1", exerciseId = tricep.id, order = 2, exerciseName = tricep.name) to cyberCrappExpandedSets("log_3"),
            WorkoutLog(id = "log_4", sessionId = "s1", exerciseId = cableFly.id, order = 3, exerciseName = cableFly.name) to cyberCrappExpandedSets("log_4", weight = 40f)
        )

        assertTrue(isRoutineModifiedFromSession(cyberCrappPushA, logs))

        val lookup = listOf(bench, ohp, tricep, cableFly).associateBy { it.id }
        val updated = buildUpdatedRoutineFromSession(
            baseRoutine = cyberCrappPushA,
            currentLogs = logs,
            exerciseLookup = { lookup[it] }
        )

        assertNotNull(updated)
        assertTrue(updated!!.isAddedToLibrary)
        assertEquals(
            listOf(bench.id, ohp.id, tricep.id, cableFly.id),
            updated.exercises.map { it.exercise.id }
        )
        assertEquals(
            listOf(SetType.WARMUP, SetType.WARMUP, SetType.REST_PAUSE),
            updated.exercises.last().sets.map { it.type }
        )
        assertEquals(40f, updated.exercises.last().sets.last().weight, 0.01f)
    }

    @Test
    fun `substituting an exercise during a session is detected and preserves set types`() {
        val logs = listOf(
            WorkoutLog(id = "log_1", sessionId = "s1", exerciseId = inclineDb.id, order = 0, exerciseName = inclineDb.name) to cyberCrappExpandedSets("log_1", weight = 75f),
            WorkoutLog(id = "log_2", sessionId = "s1", exerciseId = ohp.id, order = 1, exerciseName = ohp.name) to cyberCrappExpandedSets("log_2"),
            WorkoutLog(id = "log_3", sessionId = "s1", exerciseId = tricep.id, order = 2, exerciseName = tricep.name) to cyberCrappExpandedSets("log_3")
        )

        assertTrue(isRoutineModifiedFromSession(cyberCrappPushA, logs))

        val lookup = listOf(inclineDb, ohp, tricep).associateBy { it.id }
        val updated = buildUpdatedRoutineFromSession(
            baseRoutine = cyberCrappPushA,
            currentLogs = logs,
            exerciseLookup = { lookup[it] }
        )

        assertNotNull(updated)
        assertEquals(listOf(inclineDb.id, ohp.id, tricep.id), updated!!.exercises.map { it.exercise.id })
        assertEquals(
            listOf(SetType.WARMUP, SetType.WARMUP, SetType.REST_PAUSE),
            updated.exercises.first().sets.map { it.type }
        )
    }

    @Test
    fun `reordering exercises is detected when compared against persisted routine even after withWorkoutLogMoved`() {
        val initialLogs = listOf(
            WorkoutLog(id = "log_1", sessionId = "s1", exerciseId = bench.id, order = 0, exerciseName = bench.name) to cyberCrappExpandedSets("log_1"),
            WorkoutLog(id = "log_2", sessionId = "s1", exerciseId = ohp.id, order = 1, exerciseName = ohp.name) to cyberCrappExpandedSets("log_2"),
            WorkoutLog(id = "log_3", sessionId = "s1", exerciseId = tricep.id, order = 2, exerciseName = tricep.name) to cyberCrappExpandedSets("log_3")
        )
        val movedState = WorkoutUiState(
            logs = initialLogs,
            activeRoutine = cyberCrappPushA
        ).withWorkoutLogMoved(fromIndex = 0, toIndex = 2)

        // Comparing against the persisted baseline routine must still detect the reorder
        assertTrue(isRoutineModifiedFromSession(cyberCrappPushA, movedState.logs))

        val lookup = listOf(bench, ohp, tricep).associateBy { it.id }
        val updated = buildUpdatedRoutineFromSession(
            baseRoutine = cyberCrappPushA,
            currentLogs = movedState.logs,
            exerciseLookup = { lookup[it] }
        )
        assertEquals(listOf(ohp.id, tricep.id, bench.id), updated!!.exercises.map { it.exercise.id })
    }

    @Test
    fun `removing an exercise or changing sets is detected and saved`() {
        val logsWithRemovedExercise = listOf(
            WorkoutLog(id = "log_1", sessionId = "s1", exerciseId = bench.id, order = 0, exerciseName = bench.name) to cyberCrappExpandedSets("log_1"),
            WorkoutLog(id = "log_2", sessionId = "s1", exerciseId = ohp.id, order = 1, exerciseName = ohp.name) to cyberCrappExpandedSets("log_2")
        )
        assertTrue(isRoutineModifiedFromSession(cyberCrappPushA, logsWithRemovedExercise))

        val extraSet = SetLog(id = "extra", workoutLogId = "log_1", weight = 185f, reps = 10, type = SetType.NORMAL, isCompleted = true)
        val logsWithAddedSet = listOf(
            WorkoutLog(id = "log_1", sessionId = "s1", exerciseId = bench.id, order = 0, exerciseName = bench.name) to (cyberCrappExpandedSets("log_1") + extraSet),
            WorkoutLog(id = "log_2", sessionId = "s1", exerciseId = ohp.id, order = 1, exerciseName = ohp.name) to cyberCrappExpandedSets("log_2"),
            WorkoutLog(id = "log_3", sessionId = "s1", exerciseId = tricep.id, order = 2, exerciseName = tricep.name) to cyberCrappExpandedSets("log_3")
        )
        assertTrue(isRoutineModifiedFromSession(cyberCrappPushA, logsWithAddedSet))
    }

    @Test
    fun `CyberCrapp deload session does not falsely trigger modification and preserves REST_PAUSE when saving added exercise`() {
        fun deloadSets(logId: String) = listOf(
            SetLog(id = "${logId}_w1", workoutLogId = logId, weight = 95f, reps = 8, type = SetType.WARMUP, isCompleted = true),
            SetLog(id = "${logId}_w2", workoutLogId = logId, weight = 135f, reps = 5, type = SetType.WARMUP, isCompleted = true),
            SetLog(id = "${logId}_d1", workoutLogId = logId, weight = 165f, reps = 8, type = SetType.NORMAL, goalReps = "DELOAD (RIR 3-4)", isCompleted = true),
            SetLog(id = "${logId}_d2", workoutLogId = logId, weight = 165f, reps = 8, type = SetType.NORMAL, goalReps = "DELOAD (RIR 3-4)", isCompleted = true),
            SetLog(id = "${logId}_d3", workoutLogId = logId, weight = 165f, reps = 8, type = SetType.NORMAL, goalReps = "DELOAD (RIR 3-4)", isCompleted = true)
        )

        val unmodifiedDeloadLogs = listOf(
            WorkoutLog(id = "log_1", sessionId = "s1", exerciseId = bench.id, order = 0, exerciseName = bench.name) to deloadSets("log_1"),
            WorkoutLog(id = "log_2", sessionId = "s1", exerciseId = ohp.id, order = 1, exerciseName = ohp.name) to deloadSets("log_2"),
            WorkoutLog(id = "log_3", sessionId = "s1", exerciseId = tricep.id, order = 2, exerciseName = tricep.name) to deloadSets("log_3")
        )
        assertFalse(isRoutineModifiedFromSession(cyberCrappPushA, unmodifiedDeloadLogs, isDeload = true))

        val modifiedDeloadLogs = unmodifiedDeloadLogs + (
            WorkoutLog(id = "log_4", sessionId = "s1", exerciseId = cableFly.id, order = 3, exerciseName = cableFly.name) to deloadSets("log_4")
        )
        assertTrue(isRoutineModifiedFromSession(cyberCrappPushA, modifiedDeloadLogs, isDeload = true))

        val lookup = listOf(bench, ohp, tricep, cableFly).associateBy { it.id }
        val updated = buildUpdatedRoutineFromSession(
            baseRoutine = cyberCrappPushA,
            currentLogs = modifiedDeloadLogs,
            exerciseLookup = { lookup[it] },
            isDeload = true
        )!!
        assertEquals(
            listOf(SetType.WARMUP, SetType.WARMUP, SetType.REST_PAUSE),
            updated.exercises.first().sets.map { it.type }
        )
        assertNull(updated.exercises.first().sets.last().goalReps)
    }

    @Test
    fun `resolveResumedRoutine uses persisted routine ID first and falls back to CyberCrapp dayType overlap`() {
        val customRoutine = WorkoutRoutine(
            id = "custom_upper",
            name = "Custom Upper",
            protocol = WorkoutProtocol.GENERAL,
            exercises = listOf(RoutineExercise(exercise = bench, sets = listOf(RoutineSet(type = SetType.NORMAL))))
        )
        val cyberCrappPushB = cyberCrappPushA.copy(
            id = "routine_cybercrapp_push_b",
            name = "CyberCrapp Push B",
            exercises = listOf(RoutineExercise(exercise = inclineDb, sets = listOf(RoutineSet(type = SetType.REST_PAUSE))))
        )
        val allRoutines = listOf(cyberCrappPushA, cyberCrappPushB, customRoutine)

        // Direct persisted routine ID match works for custom routines too
        val customSession = WorkoutSession(id = "s_custom", protocol = WorkoutProtocol.GENERAL)
        assertEquals(
            customRoutine,
            resolveResumedRoutine(customSession, "custom_upper", allRoutines, emptyList())
        )

        // Empty workout without persisted routine ID returns null
        assertNull(resolveResumedRoutine(customSession, null, allRoutines, emptyList()))

        // Pre-existing CyberCrapp session without persisted routine ID resolves via dayType + exercise overlap
        val ccSession = WorkoutSession(
            id = "s_cc",
            protocol = WorkoutProtocol.CYBER_CRAPP,
            protocolDayType = ProtocolDayType.CC_A
        )
        val pushBLogs = listOf(
            WorkoutLog(id = "l1", sessionId = "s_cc", exerciseId = inclineDb.id, order = 0, exerciseName = inclineDb.name) to emptyList<SetLog>()
        )
        assertEquals(
            cyberCrappPushB,
            resolveResumedRoutine(ccSession, null, allRoutines, pushBLogs)
        )
    }
}
