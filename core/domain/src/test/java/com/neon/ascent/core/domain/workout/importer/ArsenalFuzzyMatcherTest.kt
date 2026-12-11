package com.neon.ascent.core.domain.workout.importer

import com.neon.ascent.core.domain.workout.models.Exercise
import com.neon.ascent.core.domain.workout.models.Implement
import com.neon.ascent.core.domain.workout.models.MovementType
import com.neon.ascent.core.domain.workout.models.Stance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArsenalFuzzyMatcherTest {

    private val sampleCatalog = listOf(
        Exercise(
            id = "bench_barbell",
            name = "Bench Press (Barbell)",
            description = "",
            cues = emptyList(),
            muscleGroups = listOf("Chest"),
            equipment = listOf("Barbell"),
            movementType = MovementType.COMPOUND_UPPER,
            familyId = "bench_press",
            familyName = "Bench Press",
            implement = Implement.BARBELL,
            stance = Stance.STANDARD,
            isPrimaryVariant = true
        ),
        Exercise(
            id = "incline_bench_db",
            name = "Incline Bench Press (Dumbbell)",
            description = "",
            cues = emptyList(),
            muscleGroups = listOf("Chest"),
            equipment = listOf("Dumbbell"),
            movementType = MovementType.COMPOUND_UPPER,
            familyId = "bench_press",
            familyName = "Bench Press",
            implement = Implement.DUMBBELL,
            stance = Stance.INCLINE,
            isPrimaryVariant = false
        ),
        Exercise(
            id = "ohp_barbell",
            name = "Overhead Press (Barbell)",
            description = "",
            cues = emptyList(),
            muscleGroups = listOf("Shoulders"),
            equipment = listOf("Barbell"),
            movementType = MovementType.COMPOUND_UPPER,
            familyId = "overhead_press",
            familyName = "Overhead Press",
            implement = Implement.BARBELL,
            stance = Stance.STANDING,
            isPrimaryVariant = true
        ),
        Exercise(
            id = "rdl_barbell",
            name = "Romanian Deadlift (Barbell)",
            description = "",
            cues = emptyList(),
            muscleGroups = listOf("Hamstrings"),
            equipment = listOf("Barbell"),
            movementType = MovementType.POSTERIOR_CHAIN,
            familyId = "romanian_deadlift",
            familyName = "Romanian Deadlift",
            implement = Implement.BARBELL,
            stance = Stance.STANDARD,
            isPrimaryVariant = true
        ),
        Exercise(
            id = "pullup_bodyweight",
            name = "Pull Up (Bodyweight)",
            description = "",
            cues = emptyList(),
            muscleGroups = listOf("Lats"),
            equipment = listOf("Bodyweight"),
            movementType = MovementType.BACK_WIDTH,
            familyId = "pull_up",
            familyName = "Pull-Up",
            implement = Implement.BODYWEIGHT,
            stance = Stance.STANDARD,
            isPrimaryVariant = true
        ),
        Exercise(
            id = "lat_pulldown_cable",
            name = "Lat Pulldown (Cable)",
            description = "",
            cues = emptyList(),
            muscleGroups = listOf("Lats"),
            equipment = listOf("Cable"),
            movementType = MovementType.BACK_WIDTH,
            familyId = "lat_pulldown",
            familyName = "Lat Pulldown",
            implement = Implement.CABLE,
            stance = Stance.SEATED,
            isPrimaryVariant = true
        )
    )

    @Test
    fun `matches exact and abbreviated Heavy exercise titles into Arsenal`() {
        val results = ArsenalFuzzyMatcher.matchAll(
            uniqueRawTitles = listOf(
                "Bench Press (Barbell)",
                "DB Incline Bench Press",
                "RDL (Barbell)",
                "Pullups",
                "Lat Pulldown"
            ),
            catalog = sampleCatalog
        ).associateBy { it.rawTitle }

        assertEquals(ExerciseMatchStatus.AUTO_MATCHED, results["Bench Press (Barbell)"]?.status)
        assertEquals("bench_barbell", results["Bench Press (Barbell)"]?.matchedExercise?.id)

        assertEquals(ExerciseMatchStatus.AUTO_MATCHED, results["DB Incline Bench Press"]?.status)
        assertEquals("incline_bench_db", results["DB Incline Bench Press"]?.matchedExercise?.id)

        assertEquals(ExerciseMatchStatus.AUTO_MATCHED, results["RDL (Barbell)"]?.status)
        assertEquals("rdl_barbell", results["RDL (Barbell)"]?.matchedExercise?.id)

        assertEquals(ExerciseMatchStatus.AUTO_MATCHED, results["Pullups"]?.status)
        assertEquals("pullup_bodyweight", results["Pullups"]?.matchedExercise?.id)

        assertEquals(ExerciseMatchStatus.AUTO_MATCHED, results["Lat Pulldown"]?.status)
        assertEquals("lat_pulldown_cable", results["Lat Pulldown"]?.matchedExercise?.id)
    }

    @Test
    fun `collects unknown exercises without auto-matching conflicting implements`() {
        val results = ArsenalFuzzyMatcher.matchAll(
            uniqueRawTitles = listOf(
                "Zercher Jefferson Curl (Sandbag)",
                "Bench Press (Smith Machine)"
            ),
            catalog = sampleCatalog
        ).associateBy { it.rawTitle }

        val exotic = results["Zercher Jefferson Curl (Sandbag)"]
        assertNotNull(exotic)
        assertEquals(ExerciseMatchStatus.UNKNOWN, exotic?.status)
        assertNull(exotic?.matchedExercise)

        // Conflicting implement (Smith vs Barbell) must not silently auto-match to Barbell Bench Press
        val smithBench = results["Bench Press (Smith Machine)"]
        assertNotNull(smithBench)
        assertEquals(ExerciseMatchStatus.UNKNOWN, smithBench?.status)
        assertNull(smithBench?.matchedExercise)
        assertTrue(smithBench!!.suggestions.isNotEmpty())
    }

    @Test
    fun `reuses saved user mapping before fuzzy matching and falls back if target deleted`() {
        val savedValid = HeavyExerciseMapping(
            normalizedTitle = HeavyCsvParser.normalizeKey("My Weird Back Pull"),
            rawTitle = "My Weird Back Pull",
            exerciseId = "lat_pulldown_cable"
        )
        val savedStale = HeavyExerciseMapping(
            normalizedTitle = HeavyCsvParser.normalizeKey("Deleted Custom Lift"),
            rawTitle = "Deleted Custom Lift",
            exerciseId = "non_existent_id"
        )

        val results = ArsenalFuzzyMatcher.matchAll(
            uniqueRawTitles = listOf("My Weird Back Pull", "Deleted Custom Lift"),
            catalog = sampleCatalog,
            savedMappings = listOf(savedValid, savedStale)
        ).associateBy { it.rawTitle }

        assertEquals(ExerciseMatchStatus.SAVED_MAPPING, results["My Weird Back Pull"]?.status)
        assertEquals("lat_pulldown_cable", results["My Weird Back Pull"]?.matchedExercise?.id)

        assertEquals(ExerciseMatchStatus.UNKNOWN, results["Deleted Custom Lift"]?.status)
        assertNull(results["Deleted Custom Lift"]?.matchedExercise)
    }
}
