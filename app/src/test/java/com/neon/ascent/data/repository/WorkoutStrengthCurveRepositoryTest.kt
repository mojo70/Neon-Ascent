package com.neon.ascent.data.repository

import android.content.ContextWrapper
import com.neon.ascent.core.data.local.dao.CompletedWorkingSetRow
import com.neon.ascent.core.data.local.dao.WorkoutDao
import com.neon.ascent.core.data.local.entity.ExerciseDefinitionEntity
import com.neon.ascent.core.data.repository.WorkoutRepositoryImpl
import com.neon.ascent.core.domain.workout.models.SessionSource
import com.neon.ascent.core.domain.workout.rules.StrengthCurveCalculator
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy
import java.time.Instant

class WorkoutStrengthCurveRepositoryTest {

    private fun fakeDao(
        exercises: List<ExerciseDefinitionEntity>,
        rows: List<CompletedWorkingSetRow>
    ): WorkoutDao {
        return Proxy.newProxyInstance(
            WorkoutDao::class.java.classLoader,
            arrayOf(WorkoutDao::class.java)
        ) { _, method, args ->
            when (method.name) {
                "getExerciseDefinitions" -> flowOf(exercises)
                "getCompletedWorkingSetsBetween" -> {
                    val from = args[0] as Instant
                    val to = args[1] as Instant
                    flowOf(rows.filter { !it.sessionDate.isBefore(from) && !it.sessionDate.isAfter(to) })
                }
                "getAllCompletedWorkingSetsUpTo" -> {
                    val to = args[0] as Instant
                    flowOf(rows.filter { !it.sessionDate.isAfter(to) })
                }
                "getCompletedWorkingSetsForExerciseBetween" -> {
                    val exId = args[0] as String
                    val from = args[1] as Instant
                    val to = args[2] as Instant
                    flowOf(rows.filter { it.exerciseId == exId && !it.sessionDate.isBefore(from) && !it.sessionDate.isAfter(to) })
                }
                "getAllCompletedWorkingSetsForExerciseUpTo" -> {
                    val exId = args[0] as String
                    val to = args[1] as Instant
                    flowOf(rows.filter { it.exerciseId == exId && !it.sessionDate.isAfter(to) })
                }
                else -> throw UnsupportedOperationException("Unexpected WorkoutDao call: ${method.name}")
            }
        } as WorkoutDao
    }

    private fun exerciseEntity(
        id: String,
        name: String,
        familyId: String,
        isPrimaryVariant: Boolean = true
    ) = ExerciseDefinitionEntity(
        id = id,
        name = name,
        description = "",
        cues = emptyList(),
        muscleGroups = listOf("Chest"),
        equipment = listOf("Barbell"),
        gifAssetPath = null,
        isLockedClassic = false,
        injurySubstitutions = emptyList(),
        movementType = "COMPOUND_UPPER",
        familyId = familyId,
        familyName = name,
        implement = "BARBELL",
        stance = "STANDARD",
        isPrimaryVariant = isPrimaryVariant
    )

    private fun row(
        sessionId: String,
        dateIso: String,
        source: String,
        exerciseId: String,
        weight: Float,
        reps: Int,
        isDeload: Boolean = false,
        setType: String = "NORMAL"
    ): CompletedWorkingSetRow {
        val instant = Instant.parse(dateIso)
        return CompletedWorkingSetRow(
            sessionId = sessionId,
            sessionDate = instant,
            sessionSource = source,
            isDeload = isDeload,
            workoutLogId = "log_${sessionId}_$exerciseId",
            exerciseId = exerciseId,
            weight = weight,
            reps = reps,
            setType = setType,
            setTimestamp = instant
        )
    }

    @Test
    fun getStrengthCurveForExercise_prefersNativeSameDay_fillsHeavyGap_andAppliesRepCap() = runBlocking {
        val exercises = listOf(exerciseEntity("bench_press", "Barbell Bench Press", "bench_press"))
        val rows = listOf(
            // Older HEAVY gap day
            row("heavy_old", "2026-01-10T16:00:00Z", "HEAVY", "bench_press", 205f, 5),
            // Same calendar day collision: both NATIVE and HEAVY logged
            row("native_day", "2026-02-10T16:00:00Z", "NATIVE", "bench_press", 225f, 5),
            row("heavy_dup", "2026-02-10T18:00:00Z", "HEAVY", "bench_press", 240f, 5),
            // High-rep set above cap (15 reps > 12) on same session as a 5-rep set
            row("native_cap", "2026-02-24T16:00:00Z", "NATIVE", "bench_press", 230f, 5),
            row("native_cap", "2026-02-24T16:05:00Z", "NATIVE", "bench_press", 195f, 15, setType = "WIDOWMAKER")
        )

        val repo = WorkoutRepositoryImpl(fakeDao(exercises, rows), ContextWrapper(null))
        val series = repo.getStrengthCurveForExercise(
            exerciseId = "bench_press",
            from = Instant.EPOCH,
            to = Instant.parse("2026-03-01T00:00:00Z"),
            preferNativeOverHeavy = true,
            repCap = StrengthCurveCalculator.DEFAULT_REP_CAP
        ).first()

        assertEquals("Barbell Bench Press", series.exerciseName)
        assertEquals(3, series.points.size)
        assertEquals(SessionSource.HEAVY, series.points[0].source)
        assertEquals(SessionSource.NATIVE, series.points[1].source)
        assertEquals(225f, series.points[1].bestWeight, 0.01f)
        assertEquals(5, series.points[2].bestReps)
        assertEquals(1, series.excludedHighRepSetCount)
        assertTrue(series.includesHeavyData)
    }

    @Test
    fun getStrengthCurveForExercise_emptyHistory_returnsEmptySeries() = runBlocking {
        val exercises = listOf(exerciseEntity("back_squat", "Barbell Back Squat", "squat"))
        val repo = WorkoutRepositoryImpl(fakeDao(exercises, emptyList()), ContextWrapper(null))

        val series = repo.getStrengthCurveForExercise(
            exerciseId = "back_squat",
            from = Instant.parse("2026-01-01T00:00:00Z"),
            to = Instant.parse("2026-03-01T00:00:00Z")
        ).first()

        assertTrue(series.points.isEmpty())
        assertNull(series.latestE1rm)
        assertFalse(series.progressionRate.hasEnoughData)
        assertFalse(series.stallSignal.isStalled)
    }

    @Test
    fun getMajorLiftStrengthCurves_returnsMajorLiftsWithinRange() = runBlocking {
        val exercises = listOf(
            exerciseEntity("bench_press", "Barbell Bench Press", "bench_press", isPrimaryVariant = true),
            exerciseEntity("back_squat", "Barbell Back Squat", "squat", isPrimaryVariant = true),
            exerciseEntity("cable_fly", "Cable Fly", "fly", isPrimaryVariant = false)
        )
        val rows = listOf(
            row("s1", "2026-02-01T16:00:00Z", "NATIVE", "bench_press", 225f, 5),
            row("s1", "2026-02-01T16:15:00Z", "NATIVE", "back_squat", 315f, 5),
            row("s1", "2026-02-01T16:30:00Z", "NATIVE", "cable_fly", 40f, 12)
        )

        val repo = WorkoutRepositoryImpl(fakeDao(exercises, rows), ContextWrapper(null))
        val curves = repo.getMajorLiftStrengthCurves(
            from = Instant.parse("2026-01-01T00:00:00Z"),
            to = Instant.parse("2026-03-01T00:00:00Z")
        ).first()

        assertEquals(listOf("bench_press", "back_squat"), curves.map { it.exerciseId })
    }

    @Test
    fun getMuscleMapSnapshot_comparesAgainstMatchingPrecedingBaselineAndPrefersNative() = runBlocking {
        val exercises = listOf(
            exerciseEntity("bench_press", "Barbell Bench Press", "bench_press"),
            exerciseEntity("bent_over_row", "Barbell Row", "rows")
        )
        // Active 30-day window: 2026-02-01..2026-03-03 -> Preceding 30-day baseline: 2026-01-02..2026-02-01 (exclusive)
        val rows = listOf(
            // Baseline window: 2000 push vs 2000 pull (1.00:1)
            row("base_1", "2026-01-15T16:00:00Z", "NATIVE", "bench_press", 200f, 10),
            row("base_1", "2026-01-15T16:15:00Z", "NATIVE", "bent_over_row", 200f, 10),
            // Current window: 3000 push (native) vs 2000 pull (HEAVY gap) + duplicate HEAVY push same day (dropped)
            row("curr_native", "2026-02-15T16:00:00Z", "NATIVE", "bench_press", 300f, 10),
            row("curr_heavy_dup", "2026-02-15T18:00:00Z", "HEAVY", "bench_press", 300f, 10),
            row("curr_heavy_row", "2026-02-18T16:00:00Z", "HEAVY", "bent_over_row", 200f, 10)
        )

        val repo = WorkoutRepositoryImpl(fakeDao(exercises, rows), ContextWrapper(null))
        val snapshot = repo.getMuscleMapSnapshot(
            from = Instant.parse("2026-02-01T00:00:00Z"),
            to = Instant.parse("2026-03-03T00:00:00Z"),
            preferNativeOverHeavy = true
        ).first()

        assertTrue(snapshot.hasBaselineData)
        assertTrue(snapshot.includesHeavyData)
        assertEquals(5000.0, snapshot.totalVolumeLoad, 0.01)
        val pushPull = snapshot.callouts.first {
            it.axis == com.neon.ascent.core.domain.workout.models.ImbalanceAxis.PUSH_VS_PULL
        }
        assertEquals(1.5f, pushPull.currentRatio!!, 0.01f)
        assertEquals(1.0f, pushPull.baselineRatio!!, 0.01f)
        assertEquals(
            com.neon.ascent.core.domain.workout.models.ImbalanceDirection.SHIFTED_PRIMARY,
            pushPull.direction
        )
    }

    @Test
    fun bothStrengthCurvesAndMuscleMapRespectPreferNativeOverHeavyToggle() = runBlocking {
        val exercises = listOf(
            exerciseEntity("bench_press", "Barbell Bench Press", "bench_press", isPrimaryVariant = true)
        )
        // Same calendar day: NATIVE 200x5 (e1RM ~233.3, vol 1000) and HEAVY 250x5 (e1RM ~291.7, vol 1250)
        val rows = listOf(
            row("native_same_day", "2026-02-10T16:00:00Z", "NATIVE", "bench_press", 200f, 5),
            row("heavy_same_day", "2026-02-10T18:00:00Z", "HEAVY", "bench_press", 250f, 5)
        )
        val from = Instant.parse("2026-02-01T00:00:00Z")
        val to = Instant.parse("2026-03-01T00:00:00Z")
        val repo = WorkoutRepositoryImpl(fakeDao(exercises, rows), ContextWrapper(null))

        // preferNativeOverHeavy = true -> HEAVY same-day session is excluded from BOTH curve and Muscle Map
        val curvePreferNative = repo.getStrengthCurveForExercise(
            exerciseId = "bench_press",
            from = from,
            to = to,
            preferNativeOverHeavy = true
        ).first()
        val mapPreferNative = repo.getMuscleMapSnapshot(
            from = from,
            to = to,
            preferNativeOverHeavy = true
        ).first()

        assertEquals(1, curvePreferNative.points.size)
        assertEquals(SessionSource.NATIVE, curvePreferNative.points.single().source)
        assertEquals(200f, curvePreferNative.points.single().bestWeight, 0.01f)
        assertEquals(1000.0, mapPreferNative.totalVolumeLoad, 0.01)
        assertEquals(false, mapPreferNative.includesHeavyData)

        // preferNativeOverHeavy = false -> HEAVY same-day session is included in BOTH curve and Muscle Map
        val curveIncludeHeavy = repo.getStrengthCurveForExercise(
            exerciseId = "bench_press",
            from = from,
            to = to,
            preferNativeOverHeavy = false
        ).first()
        val mapIncludeHeavy = repo.getMuscleMapSnapshot(
            from = from,
            to = to,
            preferNativeOverHeavy = false
        ).first()

        assertEquals(1, curveIncludeHeavy.points.size)
        assertEquals(SessionSource.HEAVY, curveIncludeHeavy.points.single().source)
        assertEquals(250f, curveIncludeHeavy.points.single().bestWeight, 0.01f)
        assertEquals(2250.0, mapIncludeHeavy.totalVolumeLoad, 0.01)
        assertTrue(mapIncludeHeavy.includesHeavyData)
    }
}
