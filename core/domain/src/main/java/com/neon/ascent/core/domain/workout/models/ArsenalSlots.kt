package com.neon.ascent.core.domain.workout.models

import java.util.UUID

data class ArsenalSlot(
    val id: String,
    val title: String,
    val description: String,
    val familyNames: List<String>,
    val defaultRange: String,
    val defaultMovementType: MovementType,
    val defaultMuscleGroups: List<String>
)

/**
 * Canonical 12-slot Arsenal rotation pool locked in Arsenal.md.
 * Every custom exercise or family must slot into one of these pools so
 * protocol rep ranges and substitute ranking continue to work.
 */
object ArsenalSlots {

    val all: List<ArsenalSlot> = listOf(
        ArsenalSlot(
            id = "horizontal_press",
            title = "Horizontal Press",
            description = "Chest & anterior delts press variations",
            familyNames = listOf("Bench Press", "Push-Up", "Dip"),
            defaultRange = "6–10 reps",
            defaultMovementType = MovementType.COMPOUND_UPPER,
            defaultMuscleGroups = listOf("Chest", "Anterior Delts", "Triceps")
        ),
        ArsenalSlot(
            id = "vertical_press",
            title = "Vertical Press",
            description = "Overhead press & landmine variations",
            familyNames = listOf("Overhead Press", "Landmine Press"),
            defaultRange = "6–10 reps",
            defaultMovementType = MovementType.COMPOUND_UPPER,
            defaultMuscleGroups = listOf("Shoulders", "Triceps")
        ),
        ArsenalSlot(
            id = "vertical_pull",
            title = "Vertical Pull",
            description = "Lat pulldown & vertical pull variations",
            familyNames = listOf("Pull-Up", "Chin-Up", "Lat Pulldown"),
            defaultRange = "11–20 reps",
            defaultMovementType = MovementType.BACK_WIDTH,
            defaultMuscleGroups = listOf("Lats", "Upper Back", "Biceps")
        ),
        ArsenalSlot(
            id = "horizontal_pull",
            title = "Horizontal Pull",
            description = "Rows & mid-back thickness variations",
            familyNames = listOf("Row", "Chest-Supported Row", "Face Pull"),
            defaultRange = "10–15 reps",
            defaultMovementType = MovementType.BACK_THICKNESS,
            defaultMuscleGroups = listOf("Upper Back", "Lats", "Rear Delts")
        ),
        ArsenalSlot(
            id = "quad_squat",
            title = "Quad / Squat",
            description = "Squat, leg press & lunge variations",
            familyNames = listOf("Squat", "Leg Press", "Hack Squat", "Belt Squat", "Split Squat", "Lunge"),
            defaultRange = "6–10 reps (or 20-rep widowmaker)",
            defaultMovementType = MovementType.QUAD_DOMINANT,
            defaultMuscleGroups = listOf("Quads", "Glutes")
        ),
        ArsenalSlot(
            id = "hinge",
            title = "Hinge",
            description = "Deadlift & posterior chain hinge variations",
            familyNames = listOf("Deadlift", "Romanian Deadlift", "Good Morning", "Back Extension", "KB Swing"),
            defaultRange = "6–10 reps",
            defaultMovementType = MovementType.DEADLIFT,
            defaultMuscleGroups = listOf("Hamstrings", "Glutes", "Lower Back")
        ),
        ArsenalSlot(
            id = "elbow_flex",
            title = "Elbow Flex (Biceps)",
            description = "Bicep curl variations",
            familyNames = listOf("Curl", "Jerry Curl", "Hammer Curl", "Preacher Curl"),
            defaultRange = "11–15 reps",
            defaultMovementType = MovementType.ISOLATION_UPPER,
            defaultMuscleGroups = listOf("Biceps", "Forearms")
        ),
        ArsenalSlot(
            id = "elbow_extend",
            title = "Elbow Extend (Triceps)",
            description = "Tricep extension & dip variations",
            familyNames = listOf("Tricep Extension", "Pushdown", "Skull Crusher", "Close-Grip Press", "Dip"),
            defaultRange = "11–15 reps",
            defaultMovementType = MovementType.ISOLATION_UPPER,
            defaultMuscleGroups = listOf("Triceps")
        ),
        ArsenalSlot(
            id = "delts_isolation",
            title = "Delts Isolation",
            description = "Lateral & rear delt isolation",
            familyNames = listOf("Lateral Raise", "Rear Delt Fly"),
            defaultRange = "12–20 reps",
            defaultMovementType = MovementType.ISOLATION_UPPER,
            defaultMuscleGroups = listOf("Side Delts", "Rear Delts")
        ),
        ArsenalSlot(
            id = "posterior_isolation",
            title = "Posterior Isolation",
            description = "Hamstring & glute isolation",
            familyNames = listOf("Leg Curl", "Hip Thrust", "Nordic / GHR"),
            defaultRange = "10–15 reps",
            defaultMovementType = MovementType.POSTERIOR_CHAIN,
            defaultMuscleGroups = listOf("Hamstrings", "Glutes")
        ),
        ArsenalSlot(
            id = "calves",
            title = "Calves",
            description = "Calf isolation variations",
            familyNames = listOf("Calf Raise"),
            defaultRange = "12–20 reps",
            defaultMovementType = MovementType.CALVES,
            defaultMuscleGroups = listOf("Calves")
        ),
        ArsenalSlot(
            id = "abs",
            title = "Abs",
            description = "Core & abdominal flexion",
            familyNames = listOf("Cable Crunch", "Hanging Raise", "Ab Wheel"),
            defaultRange = "12–25 reps",
            defaultMovementType = MovementType.ABS,
            defaultMuscleGroups = listOf("Abs")
        )
    )

    fun byId(slotId: String): ArsenalSlot? = all.find { it.id == slotId }

    fun createCustomVariant(
        name: String,
        parentFamilyId: String,
        parentFamilyName: String,
        movementType: MovementType,
        muscleGroups: List<String>,
        implement: Implement,
        stance: Stance = Stance.STANDARD,
        tags: List<String> = emptyList(),
        id: String = "custom_ex_${UUID.randomUUID().toString().take(8)}"
    ): Exercise {
        val cleanName = name.trim()
        return Exercise(
            id = id,
            name = cleanName,
            description = "Custom Arsenal variant ($parentFamilyName).",
            cues = emptyList(),
            muscleGroups = muscleGroups,
            equipment = listOf(implement.name.lowercase().replace('_', ' ')),
            movementType = movementType,
            familyId = parentFamilyId,
            familyName = parentFamilyName,
            implement = implement,
            stance = stance,
            tags = tags.take(3),
            isPrimaryVariant = false,
            isCustom = true
        )
    }

    fun createCustomFamily(
        name: String,
        slotId: String,
        implement: Implement,
        stance: Stance = Stance.STANDARD,
        tags: List<String> = emptyList(),
        familyId: String = "custom_fam_${UUID.randomUUID().toString().take(8)}",
        id: String = "custom_ex_${UUID.randomUUID().toString().take(8)}"
    ): Exercise {
        val slot = requireNotNull(byId(slotId)) { "Unknown Arsenal slot: $slotId" }
        val cleanName = name.trim()
        return Exercise(
            id = id,
            name = cleanName,
            description = "Custom Arsenal family slotted in ${slot.title}.",
            cues = emptyList(),
            muscleGroups = slot.defaultMuscleGroups,
            equipment = listOf(implement.name.lowercase().replace('_', ' ')),
            movementType = slot.defaultMovementType,
            familyId = familyId,
            familyName = cleanName,
            implement = implement,
            stance = stance,
            tags = tags.take(3),
            isPrimaryVariant = true,
            isCustom = true
        )
    }
}
