package com.neon.ascent.core.domain.workout.rules

import com.neon.ascent.core.domain.workout.models.Exercise
import com.neon.ascent.core.domain.workout.models.ExerciseMuscleProfile
import com.neon.ascent.core.domain.workout.models.MovementType
import com.neon.ascent.core.domain.workout.models.MuscleRegion
import com.neon.ascent.core.domain.workout.models.PushPullPlane
import com.neon.ascent.core.domain.workout.models.Stance

/**
 * Deterministic, versioned mapping from Arsenal Slot → Family → Implement/Stance
 * to primary and secondary [MuscleRegion]s, upper push/pull plane, and unilateral flag.
 *
 * Versioned alongside `ArsenalSlots`. Custom exercises fall back deterministically
 * via [Exercise.movementType] and [Exercise.muscleGroups].
 */
object ArsenalMuscleMapCatalog {

    const val VERSION: Int = 1

    /**
     * Primary-weighted volume share constants.
     * For each set, volume `weight * reps` is split proportionally across
     * primary (`1.0`) and secondary (`0.5`) regions so the sum of allocated shares
     * equals `1.0` (strict conservation of volume load).
     */
    const val PRIMARY_WEIGHT: Double = 1.0
    const val SECONDARY_WEIGHT: Double = 0.5

    private val UNILATERAL_FAMILIES = setOf(
        "split_squat",
        "lunge",
        "step_up",
        "side_plank",
        "turkish_get_up"
    )

    private val UNILATERAL_NAME_KEYWORDS = listOf(
        "single-arm",
        "single arm",
        "one-arm",
        "one arm",
        "single-leg",
        "single leg",
        "bulgarian",
        "split squat",
        "lunge",
        "step-up",
        "step up",
        "unilateral"
    )

    fun resolveProfile(exercise: Exercise): ExerciseMuscleProfile {
        val family = exercise.familyId.trim().lowercase()
        val idLower = exercise.id.trim().lowercase()
        val nameLower = exercise.name.trim().lowercase()
        val isUnilateral = detectUnilateral(exercise, family, nameLower)

        // Specific variant overrides inside multi-variant families
        val base: Triple<List<MuscleRegion>, List<MuscleRegion>, PushPullPlane> = when {
            // Hinge family variants that emphasize specific regions
            idLower.contains("hip_thrust") || nameLower.contains("hip thrust") || nameLower.contains("glute bridge") ->
                Triple(listOf(MuscleRegion.GLUTES), listOf(MuscleRegion.HAMSTRINGS), PushPullPlane.NEUTRAL)

            idLower.contains("back_extension") || nameLower.contains("back extension") || nameLower.contains("hyperextension") ->
                Triple(listOf(MuscleRegion.LOWER_BACK, MuscleRegion.GLUTES), listOf(MuscleRegion.HAMSTRINGS), PushPullPlane.NEUTRAL)

            idLower.contains("good_morning") || nameLower.contains("good morning") ->
                Triple(listOf(MuscleRegion.HAMSTRINGS, MuscleRegion.LOWER_BACK), listOf(MuscleRegion.GLUTES), PushPullPlane.NEUTRAL)

            idLower.contains("rdl") || family == "romanian_deadlift" || nameLower.contains("romanian") ->
                Triple(listOf(MuscleRegion.HAMSTRINGS, MuscleRegion.GLUTES), listOf(MuscleRegion.LOWER_BACK), PushPullPlane.NEUTRAL)

            idLower.contains("swing") || nameLower.contains("kb swing") || nameLower.contains("kettlebell swing") ->
                Triple(listOf(MuscleRegion.GLUTES, MuscleRegion.HAMSTRINGS), listOf(MuscleRegion.LOWER_BACK, MuscleRegion.CORE), PushPullPlane.NEUTRAL)

            // Horizontal Press
            family == "bench_press" -> when {
                exercise.stance == Stance.CLOSE_GRIP || nameLower.contains("close-grip") || nameLower.contains("close grip") ->
                    Triple(listOf(MuscleRegion.TRICEPS, MuscleRegion.CHEST), listOf(MuscleRegion.SHOULDERS_ANTERIOR), PushPullPlane.PUSH)
                exercise.stance == Stance.INCLINE || nameLower.contains("incline") ->
                    Triple(listOf(MuscleRegion.CHEST, MuscleRegion.SHOULDERS_ANTERIOR), listOf(MuscleRegion.TRICEPS), PushPullPlane.PUSH)
                else ->
                    Triple(listOf(MuscleRegion.CHEST), listOf(MuscleRegion.SHOULDERS_ANTERIOR, MuscleRegion.TRICEPS), PushPullPlane.PUSH)
            }

            family == "chest_fly" ->
                Triple(listOf(MuscleRegion.CHEST), listOf(MuscleRegion.SHOULDERS_ANTERIOR), PushPullPlane.PUSH)

            family == "push_up" || family == "pushup" ->
                Triple(listOf(MuscleRegion.CHEST), listOf(MuscleRegion.SHOULDERS_ANTERIOR, MuscleRegion.TRICEPS, MuscleRegion.CORE), PushPullPlane.PUSH)

            family == "dip" -> {
                val tricepFocused = exercise.muscleGroups.firstOrNull()?.equals("Triceps", ignoreCase = true) == true ||
                    nameLower.contains("bench dip") || nameLower.contains("tricep")
                if (tricepFocused) {
                    Triple(listOf(MuscleRegion.TRICEPS), listOf(MuscleRegion.CHEST, MuscleRegion.SHOULDERS_ANTERIOR), PushPullPlane.PUSH)
                } else {
                    Triple(listOf(MuscleRegion.CHEST), listOf(MuscleRegion.TRICEPS, MuscleRegion.SHOULDERS_ANTERIOR), PushPullPlane.PUSH)
                }
            }

            // Vertical Press
            family == "overhead_press" || family == "landmine_press" ->
                Triple(listOf(MuscleRegion.SHOULDERS_ANTERIOR, MuscleRegion.SHOULDERS_LATERAL), listOf(MuscleRegion.TRICEPS, MuscleRegion.CORE), PushPullPlane.PUSH)

            family == "kettlebell_thruster" ->
                Triple(listOf(MuscleRegion.QUADS, MuscleRegion.SHOULDERS_ANTERIOR), listOf(MuscleRegion.GLUTES, MuscleRegion.TRICEPS), PushPullPlane.PUSH)

            family == "kettlebell_halo" ->
                Triple(listOf(MuscleRegion.SHOULDERS_ANTERIOR, MuscleRegion.SHOULDERS_LATERAL), listOf(MuscleRegion.UPPER_BACK, MuscleRegion.CORE), PushPullPlane.NEUTRAL)

            // Delts Isolation
            family == "lateral_raise" ->
                Triple(listOf(MuscleRegion.SHOULDERS_LATERAL), listOf(MuscleRegion.UPPER_BACK), PushPullPlane.NEUTRAL)

            family == "rear_delt_fly" ->
                Triple(listOf(MuscleRegion.REAR_DELTS), listOf(MuscleRegion.UPPER_BACK), PushPullPlane.PULL)

            family == "facepull" || family == "face_pull" ->
                Triple(listOf(MuscleRegion.REAR_DELTS, MuscleRegion.UPPER_BACK), listOf(MuscleRegion.SHOULDERS_LATERAL), PushPullPlane.PULL)

            // Vertical Pull
            family == "pull_up" || family == "chin_up" || family == "lat_pulldown" ->
                Triple(listOf(MuscleRegion.LATS), listOf(MuscleRegion.UPPER_BACK, MuscleRegion.BICEPS, MuscleRegion.FOREARMS), PushPullPlane.PULL)

            family == "pullover" ->
                Triple(listOf(MuscleRegion.LATS), listOf(MuscleRegion.CHEST, MuscleRegion.TRICEPS), PushPullPlane.PULL)

            // Horizontal Pull
            family == "rows" || family == "bent_over_row" || family == "tbar_row" ||
                family == "one_arm_row" || family == "seated_row" || family == "chest_supported_row" -> {
                val lowerBackFriendly = exercise.stance == Stance.CHEST_SUPPORTED ||
                    exercise.stance == Stance.SEATED ||
                    nameLower.contains("chest-supported") ||
                    nameLower.contains("chest supported") ||
                    nameLower.contains("seated") ||
                    nameLower.contains("machine")
                val secondary = if (lowerBackFriendly) {
                    listOf(MuscleRegion.BICEPS, MuscleRegion.REAR_DELTS)
                } else {
                    listOf(MuscleRegion.BICEPS, MuscleRegion.REAR_DELTS, MuscleRegion.LOWER_BACK)
                }
                Triple(listOf(MuscleRegion.UPPER_BACK, MuscleRegion.LATS), secondary, PushPullPlane.PULL)
            }

            family == "shrug" ->
                Triple(listOf(MuscleRegion.UPPER_BACK), listOf(MuscleRegion.FOREARMS), PushPullPlane.PULL)

            // Elbow Flexion
            family == "bicep_curl" || family == "preacher_curl" || family == "jerry_curl" || family == "curl" ->
                Triple(listOf(MuscleRegion.BICEPS), listOf(MuscleRegion.FOREARMS), PushPullPlane.PULL)

            family == "hammer_curl" ->
                Triple(listOf(MuscleRegion.BICEPS, MuscleRegion.FOREARMS), emptyList(), PushPullPlane.PULL)

            // Elbow Extension
            family == "tricep_pushdown" || family == "tricep_extension" || family == "skull_crusher" ->
                Triple(listOf(MuscleRegion.TRICEPS), emptyList(), PushPullPlane.PUSH)

            // Quad / Squat
            family == "squat" -> {
                val frontLoaded = exercise.stance == Stance.FRONT ||
                    exercise.stance == Stance.GOBLET ||
                    exercise.stance == Stance.ZERCHER
                val secondary = if (frontLoaded) {
                    listOf(MuscleRegion.GLUTES, MuscleRegion.CORE, MuscleRegion.UPPER_BACK)
                } else {
                    listOf(MuscleRegion.GLUTES, MuscleRegion.HAMSTRINGS, MuscleRegion.LOWER_BACK)
                }
                Triple(listOf(MuscleRegion.QUADS), secondary, PushPullPlane.NEUTRAL)
            }

            family == "leg_press" || family == "hack_squat" || family == "belt_squat" ->
                Triple(listOf(MuscleRegion.QUADS), listOf(MuscleRegion.GLUTES), PushPullPlane.NEUTRAL)

            family == "split_squat" || family == "step_up" || family == "lunge" ->
                Triple(listOf(MuscleRegion.QUADS, MuscleRegion.GLUTES), listOf(MuscleRegion.HAMSTRINGS), PushPullPlane.NEUTRAL)

            family == "leg_extension" ->
                Triple(listOf(MuscleRegion.QUADS), emptyList(), PushPullPlane.NEUTRAL)

            // Hinge / Deadlift
            family == "deadlift" || family == "rack_pull" ->
                Triple(
                    listOf(MuscleRegion.HAMSTRINGS, MuscleRegion.GLUTES, MuscleRegion.LOWER_BACK),
                    listOf(MuscleRegion.UPPER_BACK, MuscleRegion.FOREARMS),
                    PushPullPlane.NEUTRAL
                )

            family == "kettlebell_clean" || family == "kettlebell_snatch" ->
                Triple(
                    listOf(MuscleRegion.GLUTES, MuscleRegion.HAMSTRINGS),
                    listOf(MuscleRegion.UPPER_BACK, MuscleRegion.SHOULDERS_ANTERIOR, MuscleRegion.CORE),
                    PushPullPlane.NEUTRAL
                )

            // Posterior Isolation
            family == "leg_curl" || family == "nordic" ->
                Triple(listOf(MuscleRegion.HAMSTRINGS), listOf(MuscleRegion.GLUTES), PushPullPlane.NEUTRAL)

            // Calves
            family == "calves" || family == "calf_raise" ->
                Triple(listOf(MuscleRegion.CALVES), emptyList(), PushPullPlane.NEUTRAL)

            // Core / Abs
            family == "cable_crunch" || family == "hanging_leg_raise" || family == "ab_wheel" ||
                family == "pallof" || family == "side_plank" ->
                Triple(listOf(MuscleRegion.CORE), emptyList(), PushPullPlane.NEUTRAL)

            family == "turkish_get_up" ->
                Triple(listOf(MuscleRegion.CORE, MuscleRegion.SHOULDERS_ANTERIOR), listOf(MuscleRegion.GLUTES, MuscleRegion.QUADS), PushPullPlane.NEUTRAL)

            // Carries, Grip, Neck, Rotator Cuff
            family == "farmer_carry" ->
                Triple(listOf(MuscleRegion.FOREARMS, MuscleRegion.UPPER_BACK), listOf(MuscleRegion.CORE), PushPullPlane.NEUTRAL)

            family == "wrist_curl" || family == "dead_hang" ->
                Triple(listOf(MuscleRegion.FOREARMS), listOf(MuscleRegion.LATS), PushPullPlane.PULL)

            family == "neck" ->
                Triple(listOf(MuscleRegion.UPPER_BACK), emptyList(), PushPullPlane.NEUTRAL)

            family == "cuff" ->
                Triple(listOf(MuscleRegion.REAR_DELTS), listOf(MuscleRegion.UPPER_BACK), PushPullPlane.PULL)

            else -> fallbackFromExerciseMetadata(exercise)
        }

        val primary = base.first.distinct()
        val secondary = base.second.distinct().filter { it !in primary }

        return ExerciseMuscleProfile(
            primary = primary,
            secondary = secondary,
            pushPull = base.third,
            isUnilateral = isUnilateral,
            catalogVersion = VERSION
        )
    }

    /**
     * Computes normalized primary-weighted volume share per region for [profile].
     * All returned values sum to `1.0` when at least one region is present.
     */
    fun computeRegionShares(profile: ExerciseMuscleProfile): Map<MuscleRegion, Double> {
        val raw = LinkedHashMap<MuscleRegion, Double>()
        profile.primary.forEach { region -> raw[region] = PRIMARY_WEIGHT }
        profile.secondary.forEach { region ->
            if (region !in raw) {
                raw[region] = SECONDARY_WEIGHT
            }
        }
        val totalWeight = raw.values.sum()
        if (totalWeight <= 0.0) return emptyMap()
        return raw.mapValues { (_, weight) -> weight / totalWeight }
    }

    private fun detectUnilateral(exercise: Exercise, family: String, nameLower: String): Boolean {
        if (exercise.stance == Stance.SINGLE_ARM || exercise.stance == Stance.SINGLE_LEG) return true
        if (family in UNILATERAL_FAMILIES) return true
        if (exercise.tags.any { it.equals("UNILATERAL", ignoreCase = true) }) return true
        return UNILATERAL_NAME_KEYWORDS.any { kw -> nameLower.contains(kw) }
    }

    private fun fallbackFromExerciseMetadata(
        exercise: Exercise
    ): Triple<List<MuscleRegion>, List<MuscleRegion>, PushPullPlane> {
        val mapped = exercise.muscleGroups.mapNotNull { normalizeMuscleGroupString(it) }.distinct()
        val plane = when (exercise.movementType) {
            MovementType.COMPOUND_UPPER -> {
                if (mapped.any { it in setOf(MuscleRegion.LATS, MuscleRegion.UPPER_BACK, MuscleRegion.REAR_DELTS, MuscleRegion.BICEPS) }) {
                    PushPullPlane.PULL
                } else {
                    PushPullPlane.PUSH
                }
            }
            MovementType.BACK_WIDTH, MovementType.BACK_THICKNESS -> PushPullPlane.PULL
            MovementType.ISOLATION_UPPER -> when {
                mapped.any { it == MuscleRegion.TRICEPS || it == MuscleRegion.CHEST || it == MuscleRegion.SHOULDERS_ANTERIOR } -> PushPullPlane.PUSH
                mapped.any { it == MuscleRegion.BICEPS || it == MuscleRegion.REAR_DELTS || it == MuscleRegion.FOREARMS } -> PushPullPlane.PULL
                else -> PushPullPlane.NEUTRAL
            }
            else -> PushPullPlane.NEUTRAL
        }

        if (mapped.isNotEmpty()) {
            return Triple(listOf(mapped.first()), mapped.drop(1), plane)
        }

        // Final fallback strictly by MovementType
        return when (exercise.movementType) {
            MovementType.COMPOUND_UPPER -> Triple(listOf(MuscleRegion.CHEST), listOf(MuscleRegion.SHOULDERS_ANTERIOR, MuscleRegion.TRICEPS), PushPullPlane.PUSH)
            MovementType.BACK_WIDTH -> Triple(listOf(MuscleRegion.LATS), listOf(MuscleRegion.UPPER_BACK, MuscleRegion.BICEPS), PushPullPlane.PULL)
            MovementType.BACK_THICKNESS -> Triple(listOf(MuscleRegion.UPPER_BACK, MuscleRegion.LATS), listOf(MuscleRegion.BICEPS, MuscleRegion.REAR_DELTS), PushPullPlane.PULL)
            MovementType.QUAD_DOMINANT -> Triple(listOf(MuscleRegion.QUADS), listOf(MuscleRegion.GLUTES), PushPullPlane.NEUTRAL)
            MovementType.DEADLIFT -> Triple(listOf(MuscleRegion.HAMSTRINGS, MuscleRegion.GLUTES, MuscleRegion.LOWER_BACK), listOf(MuscleRegion.UPPER_BACK), PushPullPlane.NEUTRAL)
            MovementType.POSTERIOR_CHAIN, MovementType.HAMSTRING_ISOLATION -> Triple(listOf(MuscleRegion.HAMSTRINGS, MuscleRegion.GLUTES), emptyList(), PushPullPlane.NEUTRAL)
            MovementType.CALVES -> Triple(listOf(MuscleRegion.CALVES), emptyList(), PushPullPlane.NEUTRAL)
            MovementType.ABS -> Triple(listOf(MuscleRegion.CORE), emptyList(), PushPullPlane.NEUTRAL)
            MovementType.ISOLATION_UPPER -> Triple(listOf(MuscleRegion.SHOULDERS_LATERAL), emptyList(), PushPullPlane.NEUTRAL)
            MovementType.UNDEFINED -> Triple(emptyList(), emptyList(), PushPullPlane.NEUTRAL)
        }
    }

    private fun normalizeMuscleGroupString(raw: String): MuscleRegion? {
        val norm = raw.trim().lowercase()
        return when {
            norm.contains("chest") || norm.contains("pec") -> MuscleRegion.CHEST
            norm.contains("rear delt") -> MuscleRegion.REAR_DELTS
            norm.contains("side delt") || norm.contains("lateral delt") -> MuscleRegion.SHOULDERS_LATERAL
            norm.contains("anterior delt") || norm.contains("front delt") || norm.contains("shoulder") -> MuscleRegion.SHOULDERS_ANTERIOR
            norm.contains("lat") -> MuscleRegion.LATS
            norm.contains("lower back") || norm.contains("erector") -> MuscleRegion.LOWER_BACK
            norm.contains("upper back") || norm.contains("trap") || norm.contains("neck") || norm == "back" -> MuscleRegion.UPPER_BACK
            norm.contains("bicep") || norm.contains("brachialis") -> MuscleRegion.BICEPS
            norm.contains("tricep") -> MuscleRegion.TRICEPS
            norm.contains("forearm") || norm.contains("brachioradialis") || norm.contains("grip") -> MuscleRegion.FOREARMS
            norm.contains("quad") || norm == "legs" -> MuscleRegion.QUADS
            norm.contains("hamstring") -> MuscleRegion.HAMSTRINGS
            norm.contains("glute") || norm.contains("hip") -> MuscleRegion.GLUTES
            norm.contains("calf") || norm.contains("calves") -> MuscleRegion.CALVES
            norm.contains("abs") || norm.contains("core") || norm.contains("oblique") -> MuscleRegion.CORE
            norm.contains("rotator") -> MuscleRegion.REAR_DELTS
            else -> null
        }
    }
}
