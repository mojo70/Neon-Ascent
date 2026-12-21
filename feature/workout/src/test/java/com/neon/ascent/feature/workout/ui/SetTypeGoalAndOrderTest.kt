package com.neon.ascent.feature.workout.ui

import com.neon.ascent.core.domain.workout.models.Exercise
import com.neon.ascent.core.domain.workout.models.Implement
import com.neon.ascent.core.domain.workout.models.MovementType
import com.neon.ascent.core.domain.workout.models.ProtocolRepTarget
import com.neon.ascent.core.domain.workout.models.ProtocolUiMode
import com.neon.ascent.core.domain.workout.models.SetLog
import com.neon.ascent.core.domain.workout.models.SetType
import com.neon.ascent.core.domain.workout.models.WorkoutProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class SetTypeGoalAndOrderTest {

    private val squat = Exercise(
        id = "squat_barbell",
        name = "Squat (Barbell)",
        description = "Barbell back squat",
        cues = emptyList(),
        muscleGroups = listOf("quads"),
        equipment = listOf("barbell"),
        familyId = "squat",
        familyName = "Squat",
        implement = Implement.BARBELL,
        movementType = MovementType.QUAD_DOMINANT
    )

    private val cyberCrappTargets = listOf(
        ProtocolRepTarget(
            protocol = WorkoutProtocol.CYBER_CRAPP,
            movementType = MovementType.UNDEFINED,
            setType = SetType.WARMUP,
            minReps = 5,
            maxReps = 10
        ),
        ProtocolRepTarget(
            protocol = WorkoutProtocol.CYBER_CRAPP,
            movementType = MovementType.QUAD_DOMINANT,
            setType = SetType.NORMAL,
            familyId = "squat",
            minReps = 6,
            maxReps = 10
        ),
        ProtocolRepTarget(
            protocol = WorkoutProtocol.CYBER_CRAPP,
            movementType = MovementType.QUAD_DOMINANT,
            setType = SetType.WIDOWMAKER,
            familyId = "squat",
            minReps = 20,
            maxReps = 20
        ),
        ProtocolRepTarget(
            protocol = WorkoutProtocol.CYBER_CRAPP,
            movementType = MovementType.QUAD_DOMINANT,
            setType = SetType.REST_PAUSE,
            minReps = 11,
            maxReps = 20
        )
    )

    @Test
    fun `changing POWER set to WARMUP resolves warmup goal instead of keeping power range`() {
        val updatedGoal = resolveGoalRepsForSetTypeUpdate(
            currentType = SetType.POWER,
            currentGoalReps = "6-10",
            newType = SetType.WARMUP,
            explicitGoalReps = null,
            protocol = WorkoutProtocol.CYBER_CRAPP,
            exercise = squat,
            targets = cyberCrappTargets
        )

        assertEquals("5-10", updatedGoal)
    }

    @Test
    fun `changing WIDOWMAKER set to POWER resolves power goal instead of keeping 20`() {
        val updatedGoal = resolveGoalRepsForSetTypeUpdate(
            currentType = SetType.WIDOWMAKER,
            currentGoalReps = "20",
            newType = SetType.POWER,
            explicitGoalReps = null,
            protocol = WorkoutProtocol.CYBER_CRAPP,
            exercise = squat,
            targets = cyberCrappTargets
        )

        assertEquals("6-10", updatedGoal)
    }

    @Test
    fun `changing NORMAL set to WIDOWMAKER resolves 20`() {
        val updatedGoal = resolveGoalRepsForSetTypeUpdate(
            currentType = SetType.NORMAL,
            currentGoalReps = "6-10",
            newType = SetType.WIDOWMAKER,
            explicitGoalReps = null,
            protocol = WorkoutProtocol.CYBER_CRAPP,
            exercise = squat,
            targets = cyberCrappTargets
        )

        assertEquals("20", updatedGoal)
    }

    @Test
    fun `changing newly added NORMAL set to WARMUP resolves warmup goal`() {
        val updatedGoal = resolveGoalRepsForSetTypeUpdate(
            currentType = SetType.NORMAL,
            currentGoalReps = "6-10",
            newType = SetType.WARMUP,
            explicitGoalReps = null,
            protocol = WorkoutProtocol.CYBER_CRAPP,
            exercise = squat,
            targets = cyberCrappTargets
        )

        assertEquals("5-10", updatedGoal)
    }

    @Test
    fun `preserves custom goal when type is unchanged or explicit goal is supplied`() {
        val unchangedType = resolveGoalRepsForSetTypeUpdate(
            currentType = SetType.POWER,
            currentGoalReps = "8-12",
            newType = SetType.POWER,
            explicitGoalReps = null,
            protocol = WorkoutProtocol.CYBER_CRAPP,
            exercise = squat,
            targets = cyberCrappTargets
        )
        assertEquals("8-12", unchangedType)

        val noTypeArg = resolveGoalRepsForSetTypeUpdate(
            currentType = SetType.POWER,
            currentGoalReps = "8-12",
            newType = null,
            explicitGoalReps = null,
            protocol = WorkoutProtocol.CYBER_CRAPP,
            exercise = squat,
            targets = cyberCrappTargets
        )
        assertEquals("8-12", noTypeArg)

        val explicitOverride = resolveGoalRepsForSetTypeUpdate(
            currentType = SetType.POWER,
            currentGoalReps = "6-10",
            newType = SetType.WARMUP,
            explicitGoalReps = "3-5",
            protocol = WorkoutProtocol.CYBER_CRAPP,
            exercise = squat,
            targets = cyberCrappTargets
        )
        assertEquals("3-5", explicitOverride)
    }

    @Test
    fun `deload session switching to REST_PAUSE resolves deload label`() {
        val updatedGoal = resolveGoalRepsForSetTypeUpdate(
            currentType = SetType.NORMAL,
            currentGoalReps = "6-10",
            newType = SetType.REST_PAUSE,
            explicitGoalReps = null,
            protocol = WorkoutProtocol.CYBER_CRAPP,
            exercise = squat,
            targets = cyberCrappTargets,
            isDeload = true
        )

        assertEquals("DELOAD (RIR 3-4)", updatedGoal)
    }

    @Test
    fun `buildFocusDisplayItems groups newly added warmup before power and widowmaker`() {
        val base = Instant.parse("2026-12-20T21:00:00Z")
        val w1 = SetLog(id = "w1", workoutLogId = "l1", weight = 135f, reps = 5, type = SetType.WARMUP, goalReps = "5-10", timestamp = base)
        val w2 = SetLog(id = "w2", workoutLogId = "l1", weight = 225f, reps = 5, type = SetType.WARMUP, goalReps = "5-10", timestamp = base.plusSeconds(1))
        val p1 = SetLog(id = "p1", workoutLogId = "l1", weight = 340f, reps = 0, type = SetType.POWER, goalReps = "6-10", timestamp = base.plusSeconds(2))
        val wm = SetLog(id = "wm", workoutLogId = "l1", weight = 175f, reps = 0, type = SetType.WIDOWMAKER, goalReps = "20", timestamp = base.plusSeconds(3))
        val w3 = SetLog(id = "w3", workoutLogId = "l1", weight = 315f, reps = 0, type = SetType.WARMUP, goalReps = "5-10", timestamp = base.plusSeconds(4))

        val items = buildFocusDisplayItems(listOf(w1, w2, p1, wm, w3), ProtocolUiMode.CLUSTER)

        assertEquals(listOf(w1, w2, w3, p1, wm), items)
    }

    @Test
    fun `buildFocusDisplayItems keeps warmups ahead of grouped rest-pause cluster`() {
        val base = Instant.parse("2026-12-20T21:00:00Z")
        val w1 = SetLog(id = "w1", workoutLogId = "l1", weight = 135f, reps = 5, type = SetType.WARMUP, timestamp = base)
        val rp1 = SetLog(id = "rp1", workoutLogId = "l1", weight = 225f, reps = 0, type = SetType.REST_PAUSE, clusterMiniSetIndex = 1, timestamp = base.plusSeconds(1))
        val rp2 = SetLog(id = "rp2", workoutLogId = "l1", weight = 225f, reps = 0, type = SetType.REST_PAUSE, clusterMiniSetIndex = 2, timestamp = base.plusSeconds(2))
        val rp3 = SetLog(id = "rp3", workoutLogId = "l1", weight = 225f, reps = 0, type = SetType.REST_PAUSE, clusterMiniSetIndex = 3, timestamp = base.plusSeconds(3))
        val w2 = SetLog(id = "w2", workoutLogId = "l1", weight = 185f, reps = 5, type = SetType.WARMUP, timestamp = base.plusSeconds(4))

        val items = buildFocusDisplayItems(listOf(w1, rp1, rp2, rp3, w2), ProtocolUiMode.CLUSTER)

        assertEquals(3, items.size)
        assertEquals(w1, items[0])
        assertEquals(w2, items[1])
        assertTrue(items[2] is List<*>)
        assertEquals(listOf(rp1, rp2, rp3), items[2])
    }

    @Test
    fun `partitionFocusDisplayItems separates completed warmups while preserving original set numbers`() {
        val base = Instant.parse("2026-12-20T21:00:00Z")
        val w1 = SetLog(id = "w1", workoutLogId = "l1", weight = 135f, reps = 5, type = SetType.WARMUP, isCompleted = true, timestamp = base)
        val w2 = SetLog(id = "w2", workoutLogId = "l1", weight = 225f, reps = 5, type = SetType.WARMUP, isCompleted = true, timestamp = base.plusSeconds(1))
        val w3 = SetLog(id = "w3", workoutLogId = "l1", weight = 315f, reps = 0, type = SetType.WARMUP, isCompleted = false, timestamp = base.plusSeconds(2))
        val p1 = SetLog(id = "p1", workoutLogId = "l1", weight = 340f, reps = 10, type = SetType.POWER, isCompleted = true, timestamp = base.plusSeconds(3))
        val wm = SetLog(id = "wm", workoutLogId = "l1", weight = 175f, reps = 0, type = SetType.WIDOWMAKER, isCompleted = false, timestamp = base.plusSeconds(4))

        val displayItems = buildFocusDisplayItems(listOf(w1, w2, w3, p1, wm), ProtocolUiMode.CLUSTER)
        val partition = partitionFocusDisplayItems(displayItems)

        assertEquals(listOf(IndexedValue(0, w1), IndexedValue(1, w2)), partition.completedWarmups)
        assertEquals(
            listOf(IndexedValue(2, w3), IndexedValue(3, p1), IndexedValue(4, wm)),
            partition.remainingItems
        )
    }

    @Test
    fun `formatCompletedWarmupsSummary renders concise weight and rep summary`() {
        val base = Instant.parse("2026-12-20T21:00:00Z")
        val sets = listOf(
            SetLog(id = "w1", workoutLogId = "l1", weight = 135f, reps = 5, type = SetType.WARMUP, isCompleted = true, timestamp = base),
            SetLog(id = "w2", workoutLogId = "l1", weight = 227.5f, reps = 3, type = SetType.WARMUP, isCompleted = true, timestamp = base.plusSeconds(1)),
            SetLog(id = "w3", workoutLogId = "l1", weight = 0f, reps = 10, type = SetType.WARMUP, isCompleted = true, timestamp = base.plusSeconds(2))
        )

        assertEquals("135×5 · 227.5×3 · 10r", formatCompletedWarmupsSummary(sets))
    }
}
