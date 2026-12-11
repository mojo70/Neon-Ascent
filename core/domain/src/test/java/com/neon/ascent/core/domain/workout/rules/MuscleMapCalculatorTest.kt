package com.neon.ascent.core.domain.workout.rules

import com.neon.ascent.core.domain.workout.models.CompletedWorkingSet
import com.neon.ascent.core.domain.workout.models.Exercise
import com.neon.ascent.core.domain.workout.models.ImbalanceAxis
import com.neon.ascent.core.domain.workout.models.ImbalanceDirection
import com.neon.ascent.core.domain.workout.models.Implement
import com.neon.ascent.core.domain.workout.models.MovementType
import com.neon.ascent.core.domain.workout.models.MuscleRegion
import com.neon.ascent.core.domain.workout.models.PushPullPlane
import com.neon.ascent.core.domain.workout.models.SessionSource
import com.neon.ascent.core.domain.workout.models.SetType
import com.neon.ascent.core.domain.workout.models.Stance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class MuscleMapCalculatorTest {

    private val utc = ZoneOffset.UTC

    private fun exercise(
        id: String,
        name: String,
        familyId: String,
        movementType: MovementType = MovementType.COMPOUND_UPPER,
        implement: Implement = Implement.BARBELL,
        stance: Stance = Stance.STANDARD,
        muscleGroups: List<String> = emptyList(),
        tags: List<String> = emptyList()
    ) = Exercise(
        id = id,
        name = name,
        description = "",
        cues = emptyList(),
        muscleGroups = muscleGroups,
        equipment = emptyList(),
        movementType = movementType,
        familyId = familyId,
        familyName = name,
        implement = implement,
        stance = stance,
        tags = tags
    )

    private fun workingSet(
        sessionId: String,
        dateIso: String,
        exerciseId: String,
        weight: Float,
        reps: Int,
        source: SessionSource = SessionSource.NATIVE
    ): CompletedWorkingSet {
        val instant = Instant.parse(dateIso)
        return CompletedWorkingSet(
            sessionId = sessionId,
            sessionDate = instant,
            sessionSource = source,
            isDeload = false,
            workoutLogId = "log_${sessionId}_$exerciseId",
            exerciseId = exerciseId,
            weight = weight,
            reps = reps,
            setType = SetType.NORMAL,
            setTimestamp = instant
        )
    }

    @Test
    fun catalogMapping_resolvesArsenalFamiliesStancesUnilateralAndCustomFallback() {
        val flatBench = exercise("bench_press", "Barbell Bench Press", "bench_press")
        val benchProfile = ArsenalMuscleMapCatalog.resolveProfile(flatBench)
        assertEquals(listOf(MuscleRegion.CHEST), benchProfile.primary)
        assertEquals(listOf(MuscleRegion.SHOULDERS_ANTERIOR, MuscleRegion.TRICEPS), benchProfile.secondary)
        assertEquals(PushPullPlane.PUSH, benchProfile.pushPull)
        assertFalse(benchProfile.isUnilateral)

        // Bilateral DB bench is NOT falsely flagged as unilateral
        val dbBench = exercise("db_bench", "Dumbbell Bench Press", "bench_press", implement = Implement.DUMBBELL)
        assertFalse(ArsenalMuscleMapCatalog.resolveProfile(dbBench).isUnilateral)

        // Chest-supported row removes lower back secondary vs bent-over barbell row
        val bentRow = exercise("bent_over_row", "Barbell Row", "rows", MovementType.BACK_THICKNESS, stance = Stance.BENT_OVER)
        val supportedRow = exercise("cs_row", "Chest-Supported Row", "rows", MovementType.BACK_THICKNESS, stance = Stance.CHEST_SUPPORTED)
        assertTrue(MuscleRegion.LOWER_BACK in ArsenalMuscleMapCatalog.resolveProfile(bentRow).secondary)
        assertFalse(MuscleRegion.LOWER_BACK in ArsenalMuscleMapCatalog.resolveProfile(supportedRow).secondary)
        assertEquals(PushPullPlane.PULL, ArsenalMuscleMapCatalog.resolveProfile(supportedRow).pushPull)

        // Unilateral detection for split squat & single-arm row
        val splitSquat = exercise("bulgarian", "Bulgarian Split Squat", "split_squat", MovementType.QUAD_DOMINANT, stance = Stance.SINGLE_LEG)
        val oneArmRow = exercise("one_arm_row", "One-Arm DB Row", "rows", MovementType.BACK_THICKNESS, implement = Implement.DUMBBELL, stance = Stance.SINGLE_ARM)
        assertTrue(ArsenalMuscleMapCatalog.resolveProfile(splitSquat).isUnilateral)
        assertTrue(ArsenalMuscleMapCatalog.resolveProfile(oneArmRow).isUnilateral)

        // Custom family falls back cleanly via muscleGroups + movementType
        val custom = exercise(
            id = "custom_ex_1",
            name = "Viking Sled Push",
            familyId = "custom_fam_1",
            movementType = MovementType.QUAD_DOMINANT,
            muscleGroups = listOf("Quads", "Calves")
        )
        val customProfile = ArsenalMuscleMapCatalog.resolveProfile(custom)
        assertEquals(listOf(MuscleRegion.QUADS), customProfile.primary)
        assertEquals(listOf(MuscleRegion.CALVES), customProfile.secondary)
    }

    @Test
    fun primaryWeightedAggregation_conservesTotalVolumeAndAppliesNativePreference() {
        val bench = exercise("bench_press", "Barbell Bench Press", "bench_press")
        val row = exercise("bent_over_row", "Barbell Row", "rows", MovementType.BACK_THICKNESS, stance = Stance.CHEST_SUPPORTED)
        val exercisesById = mapOf(bench.id to bench, row.id to row)

        // Bench: 200 * 10 = 2000 volume -> primary CHEST (1.0), secondary F_DELT (0.5) + TRICEPS (0.5) => 50% / 25% / 25%
        val nativeBench = workingSet("n1", "2026-03-10T17:00:00Z", bench.id, weight = 200f, reps = 10, source = SessionSource.NATIVE)
        // Duplicate HEAVY bench on same calendar day -> MUST be dropped when preferNativeOverHeavy = true
        val heavyBenchDup = workingSet("h1", "2026-03-10T19:00:00Z", bench.id, weight = 225f, reps = 10, source = SessionSource.HEAVY)
        // HEAVY row on a gap day -> kept
        val heavyRowGap = workingSet("h2", "2026-03-12T17:00:00Z", row.id, weight = 150f, reps = 10, source = SessionSource.HEAVY)

        val snapshot = MuscleMapCalculator.computeSnapshot(
            currentSets = listOf(nativeBench, heavyBenchDup, heavyRowGap),
            baselineSets = emptyList(),
            exercisesById = exercisesById,
            preferNativeOverHeavy = true,
            zoneId = utc
        )

        // Total volume = 2000 (native bench) + 1500 (heavy row gap) = 3500
        assertEquals(3500.0, snapshot.totalVolumeLoad, 0.01)
        assertEquals(2, snapshot.totalWorkingSets)
        assertTrue(snapshot.includesHeavyData)

        // Strict conservation: sum of all region volumes == totalVolumeLoad
        val sumRegions = snapshot.regionHeats.sumOf { it.volumeLoad }
        assertEquals(snapshot.totalVolumeLoad, sumRegions, 0.01)

        val chestHeat = snapshot.regionHeats.first { it.region == MuscleRegion.CHEST }
        val frontDeltHeat = snapshot.regionHeats.first { it.region == MuscleRegion.SHOULDERS_ANTERIOR }
        val tricepHeat = snapshot.regionHeats.first { it.region == MuscleRegion.TRICEPS }

        assertEquals(1000.0, chestHeat.volumeLoad, 0.01)
        assertEquals(500.0, frontDeltHeat.volumeLoad, 0.01)
        assertEquals(500.0, tricepHeat.volumeLoad, 0.01)
        assertEquals(1.0f, chestHeat.relativeHeat, 0.001f)
        assertEquals(1, chestHeat.primarySetCount)
        assertEquals(0, tricepHeat.primarySetCount)
        assertEquals(1, tricepHeat.setCount)
    }

    @Test
    fun imbalanceCallouts_detectPushPullAndQuadHamGluteDriftRelativeToUserBaseline() {
        val bench = exercise("bench_press", "Bench Press", "bench_press")
        val row = exercise("cs_row", "Chest-Supported Row", "rows", MovementType.BACK_THICKNESS, stance = Stance.CHEST_SUPPORTED)
        val legExt = exercise("leg_ext", "Leg Extension", "leg_extension", MovementType.QUAD_DOMINANT)
        val legCurl = exercise("leg_curl", "Leg Curl", "leg_curl", MovementType.HAMSTRING_ISOLATION)
        val exercisesById = listOf(bench, row, legExt, legCurl).associateBy { it.id }

        // User's own rolling baseline: balanced 1:1 push/pull (2000 vs 2000) and 1:1 quad vs ham+glute (1000 vs 1000)
        val baselineSets = listOf(
            workingSet("b1", "2026-02-05T17:00:00Z", bench.id, weight = 200f, reps = 10),
            workingSet("b1", "2026-02-05T17:10:00Z", row.id, weight = 200f, reps = 10),
            workingSet("b2", "2026-02-07T17:00:00Z", legExt.id, weight = 100f, reps = 10),
            workingSet("b2", "2026-02-07T17:10:00Z", legCurl.id, weight = 100f, reps = 10)
        )

        // Current period: push jumps to 3000 vs 2000 pull (1.50:1 = +50% vs baseline 1.00:1)
        // Lower body stays aligned: 1050 quad vs 1000 ham+glute (1.05:1 = +5% vs baseline 1.00:1)
        val currentSets = listOf(
            workingSet("c1", "2026-03-05T17:00:00Z", bench.id, weight = 300f, reps = 10),
            workingSet("c1", "2026-03-05T17:10:00Z", row.id, weight = 200f, reps = 10),
            workingSet("c2", "2026-03-07T17:00:00Z", legExt.id, weight = 105f, reps = 10),
            workingSet("c2", "2026-03-07T17:10:00Z", legCurl.id, weight = 100f, reps = 10)
        )

        val snapshot = MuscleMapCalculator.computeSnapshot(
            currentSets = currentSets,
            baselineSets = baselineSets,
            exercisesById = exercisesById,
            zoneId = utc
        )

        assertTrue(snapshot.hasBaselineData)
        assertFalse(snapshot.hasUnilateralData)
        // Without unilateral data, only the 3 core callouts are surfaced
        assertEquals(3, snapshot.callouts.size)

        val pushPull = snapshot.callouts.first { it.axis == ImbalanceAxis.PUSH_VS_PULL }
        assertEquals(1.5f, pushPull.currentRatio!!, 0.01f)
        assertEquals(1.0f, pushPull.baselineRatio!!, 0.01f)
        assertEquals(50f, pushPull.deltaVsBaselinePercent!!, 0.5f)
        assertEquals(ImbalanceDirection.SHIFTED_PRIMARY, pushPull.direction)

        val quadHam = snapshot.callouts.first { it.axis == ImbalanceAxis.QUAD_VS_HAM_GLUTE }
        assertEquals(1.05f, quadHam.currentRatio!!, 0.01f)
        assertEquals(1.0f, quadHam.baselineRatio!!, 0.01f)
        assertEquals(ImbalanceDirection.BALANCED_WITH_BASELINE, quadHam.direction)
    }

    @Test
    fun unilateralCallout_includedOnlyWhenUnilateralDataExists() {
        val bench = exercise("bench_press", "Bench Press", "bench_press")
        val splitSquat = exercise("bulgarian", "Bulgarian Split Squat", "split_squat", MovementType.QUAD_DOMINANT, stance = Stance.SINGLE_LEG)
        val exercisesById = mapOf(bench.id to bench, splitSquat.id to splitSquat)

        val baseline = listOf(
            workingSet("b1", "2026-02-05T17:00:00Z", bench.id, weight = 200f, reps = 10),
            workingSet("b1", "2026-02-05T17:10:00Z", splitSquat.id, weight = 100f, reps = 10)
        )
        val current = listOf(
            workingSet("c1", "2026-03-05T17:00:00Z", bench.id, weight = 200f, reps = 10),
            workingSet("c1", "2026-03-05T17:10:00Z", splitSquat.id, weight = 50f, reps = 10) // unilateral dropped 50%
        )

        val snapshot = MuscleMapCalculator.computeSnapshot(
            currentSets = current,
            baselineSets = baseline,
            exercisesById = exercisesById,
            zoneId = utc
        )

        assertTrue(snapshot.hasUnilateralData)
        val uni = snapshot.callouts.find { it.axis == ImbalanceAxis.UNILATERAL_SHARE }
        assertNotNull(uni)
        assertEquals(ImbalanceDirection.SHIFTED_SECONDARY, uni!!.direction)
        assertEquals(0.25f, uni.currentRatio!!, 0.01f)
        assertEquals(0.50f, uni.baselineRatio!!, 0.01f)
    }

    @Test
    fun emptyHistory_returnsZeroedHeatsAndInsufficientDataCallouts() {
        val snapshot = MuscleMapCalculator.computeSnapshot(
            currentSets = emptyList(),
            baselineSets = emptyList(),
            exercisesById = emptyMap(),
            zoneId = utc
        )

        assertEquals(0.0, snapshot.totalVolumeLoad, 0.001)
        assertEquals(0, snapshot.totalWorkingSets)
        assertFalse(snapshot.hasBaselineData)
        assertFalse(snapshot.includesHeavyData)
        assertEquals(MuscleRegion.entries.size, snapshot.regionHeats.size)
        assertTrue(snapshot.regionHeats.all { it.volumeLoad == 0.0 && it.relativeHeat == 0f })
        assertTrue(snapshot.callouts.all { it.direction == ImbalanceDirection.INSUFFICIENT_DATA && it.currentRatio == null })
        assertNull(snapshot.callouts.find { it.axis == ImbalanceAxis.UNILATERAL_SHARE })
    }
}
